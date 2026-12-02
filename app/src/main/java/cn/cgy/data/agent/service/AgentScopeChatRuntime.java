package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import cn.cgy.data.agent.domain.entities.DataAgentFile;
import cn.cgy.data.agent.prompt.SystemPrompt;
import cn.cgy.data.agent.skill.SkillManager;
import cn.cgy.data.agent.sql.business.BusinessQueryService;
import cn.cgy.data.agent.sql.business.BusinessResultAnalysisService;
import cn.cgy.data.agent.sql.schema.SchemaCatalogService;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import cn.cgy.data.agent.tools.AnalyzeFileTool;
import cn.cgy.data.agent.tools.CalculateTool;
import cn.cgy.data.agent.tools.TimeTool;
import cn.cgy.data.agent.tools.sql.BusinessResultAnalysisTool;
import cn.cgy.data.agent.tools.sql.BusinessSqlWorkflowTool;
import cn.cgy.data.agent.tools.sql.DescribeTablesTool;
import cn.cgy.data.agent.tools.sql.ExecuteSqlTool;
import cn.cgy.data.agent.tools.sql.ListTablesTool;
import cn.cgy.data.agent.tools.sql.LookupGlossaryTool;
import cn.cgy.data.agent.tools.sql.ValidateSqlTool;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.skill.repository.FileSystemSkillRepository;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.message.AssistantMessage;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.state.JsonFileAgentStateStore;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.harness.agent.HarnessAgent;
import io.modelcontextprotocol.client.McpSyncClient;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.ArrayList;
import java.util.function.BiConsumer;

/** Opt-in AgentScope execution path while history and deployment compatibility are validated. */
@Slf4j
@Service
public class AgentScopeChatRuntime {

    private record Active(HarnessAgent agent, String userId) { }

    private final ObjectMapper mapper;
    private final ChatHistoryRecorder history;
    private final FileManageService files;
    private final UserContextBuilder userContext;
    private final SkillManager skills;
    private final SchemaCatalogService schema;
    private final ListTablesTool listTables;
    private final DescribeTablesTool describeTables;
    private final ValidateSqlTool validateSql;
    private final ExecuteSqlTool executeSql;
    private final BusinessQueryService businessQueries;
    private final BusinessResultAnalysisService businessAnalysis;
    private final CalculateTool calculate;
    private final AnalyzeFileTool analyzeFile;
    private final TimeTool time;
    private final McpSyncClient chartClient;
    private final McpSyncClient tavilyClient;
    private final StringRedisTemplate redis;
    private final Map<String, Active> active = new ConcurrentHashMap<>();

    @Value("${spring.ai.deepseek.base-url}") private String baseUrl;
    @Value("${spring.ai.deepseek.api-key}") private String apiKey;
    @Value("${spring.ai.deepseek.chat.options.model}") private String modelName;
    @Value("${spring.ai.deepseek.chat.options.temperature:0.7}") private double temperature;
    @Value("${agentscope.state-directory:./data/agentscope-state}") private String stateDirectory;
    @Value("${deploy.mode:standalone}") private String deployMode;
    @Value("${skills.directory}") private String skillsDirectory;
    @Value("${data-agent.sql-workflow.chat-enabled:false}") private boolean sqlWorkflowEnabled;

    private AgentStateStore stateStore;
    private AgentScopePauseTracker pauseTracker;
    private OpenAIChatModel model;

    public AgentScopeChatRuntime(ObjectMapper mapper, ChatHistoryRecorder history,
                                 FileManageService files, UserContextBuilder userContext,
                                 SkillManager skills, SchemaCatalogService schema,
                                 ListTablesTool listTables, DescribeTablesTool describeTables,
                                 ValidateSqlTool validateSql, ExecuteSqlTool executeSql,
                                 BusinessQueryService businessQueries, BusinessResultAnalysisService businessAnalysis,
                                 CalculateTool calculate, AnalyzeFileTool analyzeFile, TimeTool time,
                                 @Qualifier("chartMcpSyncClient") McpSyncClient chartClient,
                                 @Nullable @Qualifier("tavilyMcpSyncClient") McpSyncClient tavilyClient,
                                 @Nullable StringRedisTemplate redis) {
        this.mapper = mapper;
        this.history = history;
        this.files = files;
        this.userContext = userContext;
        this.skills = skills;
        this.schema = schema;
        this.listTables = listTables;
        this.describeTables = describeTables;
        this.validateSql = validateSql;
        this.executeSql = executeSql;
        this.businessQueries = businessQueries;
        this.businessAnalysis = businessAnalysis;
        this.calculate = calculate;
        this.analyzeFile = analyzeFile;
        this.time = time;
        this.chartClient = chartClient;
        this.tavilyClient = tavilyClient;
        this.redis = redis;
    }

    @PostConstruct
    void init() {
        stateStore = "cluster".equalsIgnoreCase(deployMode)
                ? new RedisAgentScopeStateStore(java.util.Objects.requireNonNull(redis,
                        "Redis is required for AgentScope cluster state"))
                : new JsonFileAgentStateStore(Path.of(stateDirectory).toAbsolutePath());
        pauseTracker = new AgentScopePauseTracker(stateStore);
        model = OpenAIChatModel.builder().apiKey(apiKey).baseUrl(baseUrl)
                .modelName(modelName).stream(true).build();
    }

    public Flux<ChatStreamEvent> stream(String query, String conversationId, String userId,
                                        boolean online, List<String> fileIds) {
        return Flux.defer(() -> {
            history.assertConversationAvailableForUser(conversationId, userId);
            List<String> attachments = fileIds == null ? List.of() : List.copyOf(fileIds);
            if (!attachments.isEmpty()) files.linkToConversation(attachments, conversationId);
            List<DataAgentFile> conversationFiles = files.listByConversationId(conversationId);
            long turnId = IdWorker.getId();
            List<Msg> input = new ArrayList<>();
            if (!stateStore.exists(userId, conversationId)) {
                for (ChatHistoryRecorder.LegacyTurn turn : history.legacyTurns(conversationId, userId)) {
                    input.add(new UserMessage(turn.question()));
                    input.add(new AssistantMessage(turn.answer()));
                }
            }
            input.add(new UserMessage(query));
            HarnessAgent agent = buildAgent(conversationId, Long.parseLong(userId), online, conversationFiles, attachments);
            Active run = new Active(agent, userId);
            active.put(conversationId, run);
            RuntimeContext context = RuntimeContext.builder()
                    .userId(userId).sessionId(conversationId).build();
            AgentScopeEventAdapter adapter = new AgentScopeEventAdapter(conversationId);
            List<ChatStreamEvent> events = new ArrayList<>();
            return agent.streamEvents(input, context)
                    .publishOn(Schedulers.boundedElastic())
                    .handle((event, sink) -> {
                        ChatStreamEvent converted = adapter.convert(event);
                        if (converted == null) return;
                        if ("Complete".equals(converted.type())) {
                            converted = ChatStreamEvent.complete(
                                    converted.totalPromptTokens(), converted.totalCompletionTokens(),
                                    conversationId, turnId, converted.source());
                        }
                        sink.next(converted);
                    })
                    .cast(ChatStreamEvent.class)
                    .transform(stream -> persistBeforeTerminal(stream, events,
                            (completed, status) -> persistTurn(turnId, conversationId, userId,
                                    query, attachments, completed, status)))
                    .onErrorResume(error -> {
                        log.error("AgentScope chat failed: conversationId={}", conversationId, error);
                        ChatStreamEvent failure = ChatStreamEvent.error("AGENT_ERROR",
                                "回答失败，请稍后重试", error.getMessage(), null);
                        events.add(failure);
                        try {
                            persistTurn(turnId, conversationId, userId, query, attachments,
                                    List.copyOf(events), "ERROR");
                        } catch (Exception persistenceError) {
                            log.error("Failed to record AgentScope error: conversationId={}, turnId={}",
                                    conversationId, turnId, persistenceError);
                        }
                        return Flux.just(failure);
                    })
                    .doFinally(signal -> {
                        active.remove(conversationId, run);
                        agent.close();
                    });
        });
    }

    static Flux<ChatStreamEvent> persistBeforeTerminal(Flux<ChatStreamEvent> source,
                                                        List<ChatStreamEvent> events,
                                                        BiConsumer<List<ChatStreamEvent>, String> persist) {
        return source.concatMap(event -> Mono.fromCallable(() -> {
            if (event.terminal()) {
                List<ChatStreamEvent> completed = new ArrayList<>(events);
                completed.add(event);
                String status = "Paused".equals(event.type()) ? "INTERRUPTED" :
                        "Error".equals(event.type()) ? "ERROR" : "COMPLETED";
                persist.accept(List.copyOf(completed), status);
            }
            events.add(event);
            return event;
        }));
    }

    public boolean interrupt(String conversationId, String userId) {
        Active run = active.get(conversationId);
        if (run == null || !run.userId().equals(userId)) return false;
        pauseTracker.interruptRequested(conversationId, run.userId());
        run.agent().interrupt(run.userId(), conversationId);
        return true;
    }

    public boolean hasInterruptedState(String conversationId, String userId) {
        return pauseTracker.hasInterruptedState(conversationId, userId);
    }

    public void discardInterruptedState(String conversationId, String userId) {
        pauseTracker.discard(conversationId, userId);
    }

    public void deleteConversationState(String userId, String conversationId) {
        pauseTracker.delete(conversationId, userId);
    }

    private void persistTurn(long turnId, String conversationId, String userId, String query,
                             List<String> attachments, List<ChatStreamEvent> events, String status) {
        if (!attachments.isEmpty()) {
            try {
                files.linkToSession(attachments, turnId, conversationId);
            } catch (Exception e) {
                log.error("Failed to link AgentScope attachments: conversationId={}, turnId={}",
                        conversationId, turnId, e);
            }
        }
        history.record(turnId, conversationId, userId, query, events, status);
        pauseTracker.completed(conversationId, userId, "INTERRUPTED".equals(status), "ERROR".equals(status));
    }

    private HarnessAgent buildAgent(String conversationId, long userId, boolean online, List<DataAgentFile> conversationFiles,
                                 List<String> currentFileIds) {
        Toolkit toolkit = new Toolkit();
        register(toolkit, false, ToolCallbacks.from(time));
        if (sqlWorkflowEnabled) {
            var generator = SqlWorkflow.modelGenerator(model, 0.0, businessQueries.timeout());
            var query = new BusinessSqlWorkflowTool(businessQueries, conversationId, generator);
            var analysis = new BusinessResultAnalysisTool(businessAnalysis, conversationId);
            AgentScopeToolGroups.register(toolkit, mapper, "data_analysis",
                    "对已授权的查询结果进行确定性计算。", false, ToolCallbacks.from(calculate));
            AgentScopeToolGroups.register(toolkit, mapper, "data_query",
                    "将完整的业务查询需求交给共享 SQL 工作流。", true, ToolCallbacks.from(query));
            AgentScopeToolGroups.register(toolkit, mapper, "result_analysis",
                    "读取已授权查询结果引用，计算趋势摘要或绘制折线图。", true, ToolCallbacks.from(analysis));
        } else {
            AgentScopeToolGroups.register(toolkit, mapper, "data_analysis",
                    "数据查询与分析：先查看表和业务术语，再校验并执行只读 SQL。",
                    false, ToolCallbacks.from(listTables, describeTables, validateSql, calculate));
            AgentScopeToolGroups.register(toolkit, mapper, "data_query",
                    "执行经过权限校验的只读 SQL 查询；仅在需要查询数据时启用。",
                    true, ToolCallbacks.from(executeSql));
        }
        if (!conversationFiles.isEmpty()) register(toolkit, false, ToolCallbacks.from(analyzeFile));
        AgentScopeToolGroups.register(toolkit, mapper, "glossary",
                "查询业务术语的标准口径，写 SQL 前应先使用。", false,
                LookupGlossaryTool.builder().terms(schema.glossary()).build());
        if (chartClient != null) AgentScopeToolGroups.register(toolkit, mapper, "charts",
                "将数据分析结果绘制为图表。", false,
                new SyncMcpToolCallbackProvider(List.of(chartClient)).getToolCallbacks());
        if (online && tavilyClient != null) register(toolkit, false,
                new SyncMcpToolCallbackProvider(List.of(tavilyClient)).getToolCallbacks());

        String prompt = SystemPrompt.build(userContext.build(userId), sqlWorkflowEnabled);
        prompt = SessionFilePromptBuilder.append(prompt, conversationFiles, currentFileIds);
        HarnessAgent.Builder builder = HarnessAgent.builder().name("dodo-chat").model(model).sysPrompt(prompt)
                .toolkit(toolkit).stateStore(stateStore).enableTaskList().maxIters(100)
                .enableMetaTool(true)
                .workspace(Path.of(stateDirectory).toAbsolutePath().resolve("workspace"))
                .disableShellTool().disableFilesystemTools().disableWebTools()
                .disableMemoryTools().disableMemoryHooks().disableWorkspaceContext()
                .disableDefaultWorkspaceSkills().disableSubagents().disableToolsConfig()
                .disableTranscript()
                .generateOptions(GenerateOptions.builder().temperature(temperature).build());
        List<String> enabledDirs = skills.getEnabledSkillDirs();
        if (!enabledDirs.isEmpty()) {
            Path root = Path.of(skillsDirectory).toAbsolutePath().normalize();
            String[] names = enabledDirs.stream().map(Path::of)
                    .map(path -> path.toAbsolutePath().normalize())
                    .filter(path -> root.equals(path.getParent()))
                    .map(path -> path.getFileName().toString())
                    .toArray(String[]::new);
            if (names.length > 0) {
                builder.skillRepository(new FileSystemSkillRepository(root, false))
                        .skillFilter(SkillFilter.only(names));
            }
        }
        return builder.build();
    }

    private void register(Toolkit toolkit, boolean identityRequired, ToolCallback... callbacks) {
        for (ToolCallback callback : callbacks) {
            toolkit.registerAgentTool(new AgentScopeToolAdapter(callback, mapper, identityRequired));
        }
    }

}
