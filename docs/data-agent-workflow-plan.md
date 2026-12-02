# DataAgent 共享 SQL 工作流实施计划

目标是让 Olist 业务聊天与 BIRD SQLite 评测调用同一条 SQL 工作流，然后在这条链上迭代检索、验证和分析交付。第一里程碑以**两个正常入口各交付一份可追溯的结果**为完成条件。架构边界与已有评测协议分别见[架构设计](data-agent-workflow.md)和[BIRD 评测协议](bird-evaluation.md)。

## 实施进度

2026-12-01 已接入业务聊天工具和 BIRD 单题入口。两个入口分别可切换，默认使用原路径。新路径共用单候选编排、M-Schema 表示、运行 ID 和模型用量记录。业务执行复用权限与脱敏。已用固定模型响应核对业务工具的地区谓词、脱敏调用，以及 BIRD 控制器在只读 SQLite 上的生成、修复和原样导出。可选修复目前覆盖明确的执行语法或字段错误，默认关闭，正式检查器分级列在 E。

2026-12-01 本地服务启动后，BIRD 第 0 题在约 6.4 秒内返回 SQL。只读复算显示预计算字段返回 `0.904907975460123`，参考公式返回 `0.9049079754601227`，严格 EX 未命中。该请求未取得共享工作流轨迹，因此仅记录为接口与模型连通性检查。

第一次业务测试使用 `olist_se` 登录并确认 `DEPT` 范围。SSE 触发了旧工具 `validateSql`，该次测试会话随即停止。

启用两个开关并重启后，`olist_se` 和 `olist_admin` 均通过聊天入口调用 `queryBusinessData`。两组结果各 12 行，逐月金额全部与下表吻合，且均未截断。东南部运行 ID 为 `8b3820b3-6fb4-467c-8c82-6e2c111d73b3`，全国运行 ID 为 `1e96e066-1d71-4b06-b241-cece6fdcf6ee`。两次 SQL 子工作流各调用模型一次，分别耗时 2.790 秒和 1.396 秒。

BIRD 第 0 题也经同一个 `SqlWorkflow` 生成并执行，运行 ID 为 `93e78f96-6ab3-47fb-ba28-442db6def7d4`。服务端模型别名为 `deepseek-v4-flash`，模型调用一次，输入 5,486 Token，输出 3,981 Token，工作流耗时 37.657 秒。runner 已导出最终 SQL 并离线评分。预测与参考 SQL 均能执行，预测使用预计算百分比且过滤条件与参考 SQL 有差异，strict EX 为 0/1。单题报告保存在本地 `scripts/report/runs/20261201-213421-775721/predictions.report.md`。

C 的双入口接入验收通过。该单题记录供后续检索和检查器优化诊断。

2026-12-02 已将 D 的 Catalog、Schema Linking 和 M-Schema 渲染接入同一 SQL 工作流。SQLite 按数据文件与描述文件版本复用内存快照，每表采样最多 1,024 行。画像记录样本空值数、文本取值与日期形态，索引保留数据库原值。Olist 当前对订单状态和支付方式提供别名，命中后通过当前用户的权限执行链核验。快照不会存入跨用户复用的业务行值。复合外键按约束和列顺序渲染，检索不明确时保留完整结构，已有修复预算内可根据草稿引用扩充表上下文。

开发集与留出集按数据库轮转抽样，排除已用于诊断的第 0 题。两组互不重叠，均通过数据预检。上线后先用固定题集核对 EX、上下文和调用用量。[40 道开发题](../scripts/bird_eval_sets/mini-dev-2026-dev40.txt) · [20 道留出题](../scripts/bird_eval_sets/mini-dev-2026-holdout20.txt)

离线验证已成功为实际 BIRD 的 11 个 SQLite 库生成 Catalog。第 0 题的 Schema 渲染从 20,207 字符降至 11,098 字符，仍保留该库的 3 张表。该对比只测 Schema 文本长度，模型用量和 EX 由在线回归衡量。Java 47 个测试、Python 10 个测试通过。

D 版本首次在线冒烟选取开发题 1、123 和 429。三题均经版本化 Catalog 生成并执行 SQL，各调用模型一次，严格 EX 为 2/3。累计输入 6,230 Token，输出 6,094 Token。第 123 题的旧检索只保留了 1/8 张表。离线重放发现，采样未覆盖指定标题，问题里的 `post` 也未召回复数表名 `posts`，只剩无关的 `badges` 命中。预测 SQL 使用的本地编辑者显示名为空，而通过声明外键可取得用户显示名。随后补上表名的单复数召回，并用外键角色与目标字段召回 `users`。原冒烟报告保存在本地 `scripts/report/runs/20261202-010513-687567/`。

修订后用第 123 题及真实 SQLite 库离线重放，检索选中 `badges`、`posts`、`users`，并在上下文中标明 `posts.LastEditorUserId = users.Id` 可取得 `users.DisplayName`。新增独立样例覆盖标题不在样本且有无关词命中的情况。Java 48 个测试和 Python 10 个测试通过。

重启后在线复测第 123 题，确认 SQL 使用 `posts.LastEditorUserId = users.Id` 并返回 `users.DisplayName`，严格 EX 从未命中变为命中。日志记录 3/8 张上下文表、一次模型调用、输入 1,332 Token、输出 170 Token，接口耗时约 3.6 秒。运行 ID 为 `33f2747d-f0e9-4afd-8ab9-4d039989f6ea`，复测报告保存在本地 `scripts/report/runs/20261202-011314-435718/`。

D 阶段固定 40 道开发题已跑完。使用 `deepseek-v4-flash` 服务商别名、官方 evidence、单候选，每题一次模型调用，并发数 3。严格 EX 为 **33/40（82.5%）**。38 题提交的 SQL 可执行，其中 5 题结果不符，另 2 题由共享工作流报告 SQLite 执行错误。40 题的输入和输出分别为 77,397 和 127,474 Token。接口耗时 P50 为 10.0 秒、P95 为 69.4 秒，整批含离线评分约 5 分 9 秒。25 题缩减了上下文表，提示词上下文长度中位数为 6,249 字符。第 123 题在此批仍命中。

本批用于 E 的同题对照，其中第 123 题曾用于调整召回。第 40、217 题的响应目前只保留执行错误类别，优先补 SQL 草稿和数据库诊断。其余错误包括空结果（22）、编辑者显示名来源（148）、统计粒度与去重（183、320）、一条开支内的多商品拆分（326）。报告、逐题用量和运行 ID 保存在本地 `scripts/report/runs/20261202-011550-275733/` 的 `predictions.report.md` 和 `workflow_metrics.json`。

2026-12-02 已将 E 的检查、诊断和修复预算接入共享工作流。业务聊天和 BIRD 都可获得结构化检查结果。BIRD 开发接口及 runner 保留失败草稿、诊断、停止原因、执行耗时及模型用量，离线评分可复算首稿与最终结果。缺列、合法空结果、JOIN 金额放大、重复 SQL、重复诊断、权限拦截、输出列顺序和 SQLite 超时均已纳入固定回归。真实模型复测待新版 dev 服务运行。

E 的四题在线诊断已完成。服务实际加载 `maxRepairs=0`、总预算 110 秒。使用 `deepseek-v4-flash` 服务商别名和官方 evidence，严格 EX 为 **1/4**，与 D 的相同四题一致。模型调用 4 次，输入 9,102 Token，输出 16,120 Token。四题均保存 SQL 草稿和停止原因。报告保存在本地 `scripts/report/runs/20261202-013908-843717/`。

| 题号 | 在线结果 | 诊断与离线核对 |
| --- | --- | --- |
| 22 | 执行成功，空结果 | `EMPTY_RESULT`。CDS 编码以带前导零的文本存储，按题面数字直接匹配字符串查不到记录。 |
| 40 | 执行成功，空结果 | `EMPTY_RESULT`。`School Type LIKE 'Regular%'` 没有匹配值，样例 CDS 编码带前导零。人工调整两处后得到三行。其中样例学校仍因 CDS 文本关联未匹配到 SAT，两个 SAT 指标为空。 |
| 123 | 严格 EX 命中 | 通过 `LastEditorUserId` 关联 `users.DisplayName`，首稿一次调用。 |
| 217 | 执行失败 | `SQL_SYNTAX_ERROR`，停止原因 `REPAIR_LIMIT`。保存的 SQL 多嵌套了两层 `REPLACE(`。离线去掉多余嵌套后返回三行，严格 EX 命中。 |

重启后单测第 217 题，确认运行配置为 `maxRepairs=2`、总预算 110 秒。模型首稿返回三行，严格 EX 命中，停止原因 `SUCCEEDED`。共一次模型调用、零次修复，输入 988 Token，输出 6,754 Token，接口耗时约 38.2 秒。记录保存在本地 `scripts/report/runs/20261202-014401-347814/`，运行 ID 为 `710647d7-9533-4f38-a67c-c24c2e725531`。本次确认修复预算生效和首稿正确时的停止行为。

第 217 题的固定草稿回放已通过离线预检。原始草稿触发 `SQL_SYNTAX_ERROR`，固定修复返回三行并命中严格 EX。在线回放仅将修复步骤交给真实模型，每次回放最多发起一次模型调用。

第 217 题的定向在线修复通过。原始草稿再次触发 `SQL_SYNTAX_ERROR`，`deepseek-v4-flash` 一次修复消除了多余的 `REPLACE` 嵌套。最终 SQL 返回三行，用 runner 独立复算后确认严格 EX 从未命中变为命中。真实模型调用一次，输入 1,583 Token，输出 6,747 Token，工作流耗时约 31.7 秒，停止原因 `SUCCEEDED`。运行 ID 为 `5aa8bb3a-702d-4ea1-a762-2eeab4b8d844`，报告保存在本地 `scripts/report/runs/repair-replay-217-8339005445523399991/repair-replay.json`。定向回放分数独立记录。

E 的 40 题开发集配对评测已完成。沿用 D 的题号、数据版本、`deepseek-v4-flash`、evidence 和并发数 3。E 逐题验证了 `maxRepairs=2` 和 110 秒预算。批次在应用重启时保留已完成的 3 题，恢复后续跑 37 题。第 40 题中断的首次请求曾开始调用模型，未返回可用的 Token 统计。下表使用最终纳入评分的每题一次请求，另记录第 40 题的中断。

| 指标 | D | E |
| --- | ---: | ---: |
| 严格 EX | 33/40（82.5%） | 33/40（82.5%） |
| 最终 SQL 可执行 | 38/40 | 40/40 |
| 模型调用 | 40 | 42 |
| 输入 Token | 77,397 | 84,548 |
| 输出 Token | 127,474 | 130,467 |
| 接口耗时 P50 / P95 | 10.0 / 69.4 秒 | 8.3 / 58.0 秒 |

E 当轮首稿命中 31 题，两次缺列修复将第 185、429 题从错转对，最终命中 33 题。修复额外使用 7,151 个输入 Token、1,852 个输出 Token。D 到 E 的配对中，第 148、183、217 题从错转对，第 152、155、158 题从对转错。这六题的 E 结果均来自首稿。逐题得分、诊断和重启恢复记录保存在本地 `scripts/report/runs/20261202-015529-492668/paired_comparison.json`。

### E 的七题离线复盘

用原批次的 SQLite 库、保存的 SQL 和同一套严格 EX 评分回放。七题的预测均可执行，各自至少有一个人工调整版本与参考结果一致。回放过程中模型调用为零。变体、探查 SQL 和逐行结果保存在本地 `scripts/report/runs/20261202-015529-492668/offline_semantic_review.json`。

| 题号 | 已验证的结果差异 | 可供工作流使用的证据 |
| --- | --- | --- |
| 22 | 将题面 CDS 字符串换成原库带前导零的 `01612590136051`，由零行变成一行并命中 EX。 | 目标字段存储的是文本编码。只有实际查到唯一的原始值时才提供候选，保留前导零。 |
| 40 | 学校类型 `Regular School` 在 7,778 条符合非特许及人数条件的记录中为零。单独纠正类型或编码只能得到部分结果。同时修正两处后得到三行，仍缺 SAT 指标。对齐两个表的 CDS 表示后才命中 EX。 | `schools` 存储 `04615150435602`，`satscores` 存储 `4615150435602`。字面量检查和跨表键映射分别提供证据。 |
| 152 | 两年各限制正消费得到 1,516 人，去掉两年的正值限制后得到 1,517 人，命中 EX。多出的一人两年都有记录，均无正消费值。 | 区分存在月度记录与存在正消费。第 159 题明确限制实际购油月份，去掉同类正值条件会把正确的 6.02 改为 3.01。 |
| 155 | 用题面指定的 `Price > 1000` 后，首尾间隔由 4,524 分钟变为 3,670 分钟，命中 EX。 | 字典同时给出存储字段 `Price` 和派生指标 `total price = Amount × Price`。指标绑定应保留两者的字段来源和适用词义。 |
| 158 | 原预测返回一行 `NULL`。只替换年度提取仍算错，同时按原值截取年和月后得到 338,745,665，命中 EX。 | `yearmonth.Date` 的 383,282 个值均使用 `YYYYMM` 文本。Catalog 的日期画像可补上该格式，并将解析方式传入上下文。 |
| 320 | 按会员行计数得一所学院、8 行。改按 `major_id` 去重后，得到两个并列学院，各 6 个专业，命中 EX。 | 聚合前先绑定要计数的实体及其主键，确认关联后是否会重复。 |
| 326 | 按整条描述计数得到 Pizza 7 条。18 条食品开支中有 11 条描述含逗号，拆成商品后得到 Water 10 条，命中 EX。 | 标明一条描述可含多个商品。输出的计数单位是开支记录，统计时保留 `expense_id`。 |

第 44 题的预测和参考均为零行，作为合法空结果对照。第 159 题保留用户明确要求的正消费过滤。第 185、429 题保留已验证的缺列修复路径。参考 SQL 仅参与离线定位与评分。

### D/E 历史候选池

两轮 40 题的 Catalog 版本、上下文字符数和首稿输入 Token 逐题一致。两轮最终 SQL 各答对 33 题。把两轮 SQL 作为离线候选池后，30 题两条都对，6 题只有一条对，4 题两条都错。按参考结果挑选的候选池上限为 36/40（90%）。这个上限用已有轨迹计算，真实选择效果需另外验证。

33 题的两条 SQL 都能执行且结果一致，其中 30 题正确。另有 5 题两条都能执行但结果不同，只有其中一条正确。剩余 2 题只有 E 的 SQL 可执行，其中 1 题正确。逐题执行对照保存在本地 `scripts/report/runs/20261202-015529-492668/offline_candidate_pool.json`。两条候选意见不同时，以可验证的字段格式、筛选字段和统计主键作为选择依据。

### 固定验收数据

Olist 样例从原始订单、订单项和客户 CSV 计算，东南部对应 ES、MG、RJ、SP。用于核对 `olist_admin` 与 `olist_se` 的实际查询结果。金额单位为 BRL。

| 月份 | 全国 GMV | 东南部 GMV |
| --- | ---: | ---: |
| 2017-01 | 136943.46 | 82734.54 |
| 2017-02 | 283561.69 | 166907.70 |
| 2017-03 | 425617.96 | 269557.95 |
| 2017-04 | 405848.61 | 264134.51 |
| 2017-05 | 582710.83 | 358504.57 |
| 2017-06 | 499652.24 | 323530.59 |
| 2017-07 | 578753.73 | 372343.22 |
| 2017-08 | 661903.52 | 402033.64 |
| 2017-09 | 717102.72 | 450358.79 |
| 2017-10 | 764756.03 | 475761.42 |
| 2017-11 | 1172191.68 | 765979.06 |
| 2017-12 | 861526.77 | 576974.62 |

MySQL 核对用 `scripts/olist/smoke_queries.py` 中的“2017 年月度 GMV”查询。东南部核对另加 `AND o.dept_id = 404`。将该条件放在人工核对 SQL 中，工作流执行时由数据权限策略注入。

BIRD 固定使用 Mini-Dev SQLite 第 0 题 `california_schools`，保留 evidence。参考 SQL 已在只读数据库中离线复核。旧批次轨迹保留为诊断材料。样例的模型输出与 strict EX 留待 C 的在线冒烟。

## 1. 交付顺序

| 工作包 | 前置 | 交付物 | 进入下一步的依据 |
| --- | --- | --- | --- |
| A · 固定验收样例 | 当前工作树 | 输入样例、独立预期、旧轨迹清单 | 可以在本地复核答案与权限范围 |
| B · 单候选工作流与两套执行策略 | A | 一次生成、执行回执、阶段轨迹 | 固定 SQL 经两种适配器得到正确且隔离的结果 |
| C · 接通业务聊天与 BIRD | B | 双入口接入、按入口切换、首次端到端验收 | 同一编排器出现在两份真实入口轨迹中 |
| D · Catalog、Linking 与 Renderer | C | 版本化目录、值索引、结构化上下文和 M-Schema 输出 | 检索命中、连接路径及权限样例通过 |
| E · 检查与有界修复 | D | 分级诊断、修复记录、预算控制 | 有问题的 SQL 可修复，原本正确的查询可交付 |
| F · 第二候选实验（条件触发） | E，且仍有可区分的语义错误 | 第二种生成方式、候选选择与成本对比 | 固定题集上，新增正确答案能体现到最终选择中 |
| G · 计算、图表与报告 | C；可与 D、E 独立推进 | 结果引用、下游依赖、失败恢复 | Olist 从查询到图表及报告的交付验收通过 |

建议将每个工作包作为独立评审单元。C 是第一交付节点，E 是第一版优化方案的冻结节点。F 由 E 的错误分析决定是否投入，G 可以直接消费 C 定义的结果契约。

## 2. 第一里程碑的开发清单

### A · 先把“通过”变成可核对的结果

- [ ] 选用“给出 2017 年每月 GMV”作为业务验收题。按字典独立准备 MySQL 核对查询，分别保存全国账号和地区账号的预期月份、金额及顺序。含运费，排除取消及不可用订单。选择至少一个两种账号结果确有差别的月份。[Olist 业务口径](../app/src/main/resources/schema/data_agent-olist.yml)
- [ ] 选一道未用于调参的 BIRD SQLite 题作入口冒烟样例，固定题号、库、数据版本与 evidence 设置。Gold 仅用于验收端。旧批次里保留一个解析失败或超时样例，用于验证失败是否被正确记录。
- [ ] 记录当前工作版本、已有业务工具和返回格式。执行下文的本地数据预检与相关回归。已有失败先记录为当前状态，后续在同一环境比较。

### B · 在共享服务中跑通一条 SQL

- [ ] 在共享包 `sql.workflow` 建立编排入口。输入包括问题、数据源、方言、授权上下文和预算。服务端绑定执行策略，BIRD 可附逐题 evidence。返回选中候选 SQL、实际执行回执、结果引用、完整或截断标记、失败原因和 run ID。
- [ ] 先把现有字典／自省接入一个最小结构化上下文，复用已有 M-Schema 格式。首版顺序固定为取上下文、一次生成、校验、执行、交付。用可注入的固定模型响应验证编排和计数。完整画像与索引在 D 接入。
- [ ] 抽取现有业务执行逻辑，令旧 `executeSql` 工具与新工作流共同使用只读校验、权限改写、EXPLAIN、执行和脱敏。BIRD 适配器使用 SQLite 只读执行并保留原始候选。两种策略均记录运行阶段，结果摘要只包含调用者可见的数据。[业务执行链](../app/src/main/java/cn/cgy/data/agent/sql/execution/BusinessQueryExecutor.java) · [SQLite 执行器](../app/src/main/java/cn/cgy/data/agent/service/bird/sqlite/SqliteQueryExecutor.java)
- [ ] 用固定 SQL 验证四条路径：业务成功、缺失身份被拒绝、SQLite 成功、SQLite 执行错误。将业务结果与 A 的独立预期对照。用超出预览行数的 SQLite 样例验证预览截断与完整执行结果各自的处理。

### C · 用两个正常入口完成第一次交付

- [ ] 在聊天运行时将数据库任务注册为共享 SQL 工作流工具。身份沿现有运行时注入。已切换的请求由该工具负责查询，外层 Agent 消费返回的数据产物，避免同一问题重复生成与执行。[聊天运行时](../app/src/main/java/cn/cgy/data/agent/service/AgentScopeChatRuntime.java)
- [ ] 在 BIRD 的 `/bird/eval/question` 将题目适配成同一工作流请求。保留响应 DTO、题号、SQL 输出与 runner 导出格式。评测 profile 和 endpoint 注册条件沿用现有设置。[BIRD 服务](../app/src/main/java/cn/cgy/data/agent/service/bird/BirdEvalService.java) · [评测 runner](../scripts/bird_eval_runner.py)
- [ ] 为两个入口保留独立切换选项。先用固定生成结果从正常入口走通，检查选中 SQL、执行回执与交付结果一一对应。阶段日志能区分 SQL 子工作流的模型调用和外层聊天调用。
- [x] **首次付费冒烟。** 从真实聊天入口提交 A 的 Olist 问题，并从 BIRD runner 提交一道题。运行 ID、Olist 数字核对结果、BIRD 预测及离线评分见上方实施进度。

**切换判据。** 同一工作流在两个入口各完成一次生成与交付，业务权限回归和预测格式兼容性均通过。若切换后出现权限、脱敏或结果错绑问题，关闭受影响入口的新路径，保留 run ID 并回放固定样例。权限拒绝的单次请求立即结束，不能自动改走旧路径。

## 3. 优化工作包与验收样例

### D · 把数据库知识做成可检索的输入

- [x] 将 Olist 字典、JDBC 自省和 BIRD 字段描述映射为带版本及来源的 Catalog。SQLite 快照与取值索引一同发布，刷新失败时保留已接入的旧快照。业务术语来自人工维护的 YAML。[Catalog](../app/src/main/java/cn/cgy/data/agent/sql/schema/SqlCatalog.java) · [BIRD 元数据采集](../app/src/main/java/cn/cgy/data/agent/service/bird/sqlite/SqliteSchemaProvider.java)
- [x] 按术语、表列和真实值检索 Schema，再补全外键路径。Renderer 优先保留字段、键和公式，按长度压缩字段描述。在已有修复预算内，首条 SQL 草稿引用遗漏表时补充上下文。[Linker](../app/src/main/java/cn/cgy/data/agent/sql/schema/SchemaLinker.java)
- [x] 本地样例覆盖别名确认、跨表路径与复合键、快照版本变更、刷新失败回退、地区值隔离和反向 Linking。[样例测试](../app/src/test/java/cn/cgy/data/agent/sql/schema/SchemaLinkingTest.java)
- [x] 在加载 D 版本的 dev 服务上对固定开发集做模型回归，记录 EX 与每题上下文、模型用量和耗时。留出集用于方案定型时的验证。

### E · 让修复能改对，也能停下

- [x] 现有 BIRD 验证工具与共享工作流复用列数量、别名和顺序检查。业务查询在用户明确指定输出列时启用检查，Mini-Dev 请求沿用题目和 evidence。已识别的语法、表或字段错误可触发定向修复。空结果、SQLite 斜杠日期常量和声明外键涉及的 JOIN 放大只返回提示。诊断包含规则、依据和建议。[共享检查器](../app/src/main/java/cn/cgy/data/agent/sql/workflow/SqlChecks.java)
- [x] 每题一个主候选，最多两次模型修复，默认零次。上下文准备、模型和 SQL 执行均记入题目耗时。BIRD 的模型与 SQLite 执行使用剩余时间，业务 MySQL 查询使用现有 JDBC 超时，下一次模型调用前检查工作流剩余时间。SQL 或诊断重复、权限拒绝及预算耗尽都有明确的停止原因。[编排器](../app/src/main/java/cn/cgy/data/agent/sql/workflow/SqlWorkflow.java)
- [x] 固定样例已覆盖缺列修复、合法空结果、JOIN 放大和重复停止。runner 保存每次诊断，以同一批有轨迹的题复算错转对、对转错、调用和 Token。官方格式只导出最终选择的 SQL。[工作流回归](../app/src/test/java/cn/cgy/data/agent/sql/workflow/SqlWorkflowIntegrationTest.java) · [评测 runner](../scripts/bird_eval_runner.py)
- [x] 在线复测四题，确认草稿、诊断和调用数可追溯。已收集到第 217 题的可修复错误，第 22、40 题的空结果保持提示，第 123 题继续命中。[E 四题验收集](../scripts/bird_eval_sets/mini-dev-2026-e-regression.txt)
- [x] 以 `SQL_WORKFLOW_MAX_REPAIRS=2` 启动后单测第 217 题。追踪确认配置已生效，首稿直接命中且没有修复调用。
- [x] 回放第 217 题失败草稿，触发一次真实模型修复。最终 SQL 严格 EX 命中，新增真实调用一次。
- [x] 用相同 40 道题完成配对。两轮最终 EX 均为 82.5%，E 在本轮首稿上修复两道缺列错误，40 道题均提交可执行 SQL。

### F · 只在单候选留下明确缺口时试第二候选

- [x] 离线确定首批语义分歧。第 320 题对照会员行与专业实体计数，第 326 题对照整条描述与拆分商品后的记录计数。第二候选生成前显式写出计数主键和结果粒度。字段格式及口径能够由元数据确认的样例，先作为 Catalog、Linking 和输出提示的回归。
- [x] 接入业务聊天与 BIRD 共用的工作流。检测到实体计数或按记录统计多个商品的粒度分歧时，同一模型生成一条第二候选。第二候选仍走原执行策略。保留过滤及关联条件且粒度证据明确时直接选择，完整结果一致时复用首稿，其余分歧最多比较一次。无法确认或第二稿执行失败时交付首稿。本轮每题最多三次模型调用，首稿已进入 E 修复时沿用原修复预算。[工作流](../app/src/main/java/cn/cgy/data/agent/sql/workflow/SqlWorkflow.java) · [粒度检查](../app/src/main/java/cn/cgy/data/agent/sql/workflow/SqlGrainCheck.java)
- [x] 用第 320、326 题保存的首稿和人工变体经原 SQLite 库回放。两题都只经过一次第二候选生成，直接基于粒度证据选中第二稿，最终严格 EX 命中。回归覆盖合法空结果、权限拒绝、结果一致、无效候选和一次比较后仍不确定。runner 分别记录首稿、候选池、最终 EX、触发覆盖及额外调用。[离线回归](../app/src/test/java/cn/cgy/data/agent/service/bird/SqlCandidateSelectionTest.java)
- [x] 开启 `SQL_WORKFLOW_SECOND_CANDIDATE_ENABLED=true` 运行固定四题。首稿 **2/4**，候选池与最终结果均为 **3/4**。触发 1/4，新增一次生成和一次比较，错转对 1 题，对转错 0 题。第 44、159 题各一次模型调用并命中。逐题结果见下方四题验收记录。[F 四题验收集](../scripts/bird_eval_sets/mini-dev-2026-f-grain.txt)
- [x] 新版服务重启后单测第 320 题。线上首稿以 `COUNT(*)` 统计会员行，第二稿改为按 `major_id` 去重，严格 EX 从错转对。保存的 `COUNT(m.member_id)` 首稿已通过离线回归。
- [x] 冻结同模型方案后测试六道新题，题号与开发集和留出集互斥。首稿和最终均为 4/6，第二候选触发 0/6。合法空结果和显式计数单位两个对照均通过。[新题验收集](../scripts/bird_eval_sets/mini-dev-2026-f-prospective6.txt)
- [x] 重启后的第 329 题在线复测。补充 evidence 后触发第二候选，最终严格 EX 从未命中变为命中。只增加一次生成。
- [x] 在三道已诊断的触发题上固定首稿、第二路提示、上下文和选择器，对照 Flash 与 Pro。两组都选中三条正确的第二稿。按本次延迟和模型单价选择 Flash 作为默认候选模型。[模型对照](#f-第二候选模型对照)
- [x] 用原定 20 题验收冻结的 Flash 同模型方案，严格 EX 为 13/20。另报旧归档未出现的 16 题，命中 11 题。全批第二候选触发 0 次，模型调用 20 次。后续比较异模型准确率时优先收集同模型候选曾错的触发样例。[留出验证](#f-留出验证)

参考方案各自处理候选多样性和选择。AskData 扰动同一模型的随机种子和 Schema 字段顺序，执行三条候选后按结果投票。XiYan-SQL 把五种生成器与两种 Schema 组合，按执行结果分组后用专训选择器排序。Agentar-Scale-SQL 将多模型 ICL 候选与专训推理候选合并，再做组间锦标赛。DeepEye-SQL 在同一模型上使用 Skeleton、ICL 和分解生成三路，执行结果一致性较高时直返，分歧时才进行比较。[AskData §4](https://arxiv.org/pdf/2505.19988v2#page=5) · [XiYan-SQL 消融](https://arxiv.org/html/2507.04701v2#S4.SS3) · [Agentar-Scale-SQL 流程](https://arxiv.org/html/2509.24403#S3) · [DeepEye-SQL 生成与选择](https://github.com/HKUSTDial/DeepEye-SQL/blob/master/app/pipeline/sql_selection/sql_selection.py#L285-L389)

F 首轮用同一模型生成一条基于输出粒度的第二候选。初稿、Catalog、evidence 和预算固定，按主键、字段格式和过滤契约核对分歧。仅在现有证据无法决定时才比较两条 SQL。第二候选能提高覆盖后，再保持候选提示和选法相同，测试第二路换模型的边际收益。两个阶段都报告候选池覆盖、最终 EX、对转错题数、触发覆盖率及每个新增正确答案的调用成本。[DeepEye-SQL 置信门控](https://arxiv.org/html/2510.17586#S3.SS5)

### G · 让分析节点复用已授权的结果

- [x] 从“画出 2017 年每月 GMV 趋势”接入 SQL → 计算或整理 → 图表 → 回答。查询建立结果引用并携带列、单位、粒度、指标口径和完整性。Agent 用摘要回答，需要明细时用 `readBusinessResult` 读取同一引用。
- [x] 离线注入图表工具失败并用同一引用重试，业务 SQL 调用仍为一次。测试覆盖账号、会话、数据权限、Catalog 版本、引用过期及结果完整性。引用失效后由 Agent 重新走授权和查询。[离线回归](../app/src/test/java/cn/cgy/data/agent/sql/business/BusinessResultAnalysisTest.java)
- [x] 全国与东南地区账号通过真实模型、Agent 对话接口和图表工具验收。每个账号只提交一次业务查询，摘要、图表和最终回答均对应同一结果。参见 [G 双账号验收](#g-双账号验收)。

已授权结果由当前应用进程持有，最长保留 20 分钟。摘要、预览和图表使用前重新核对账号、会话、有效数据权限和 Catalog 版本。结果须完整才能用于趋势图。图表工具失败时可以用原引用重试。进程重启、引用过期或权限变化后，Agent 重新走授权和查询。

## 4. 执行与成本控制

以下命令从仓库根目录运行。第一组用于实施期间的数据预检与回归，不需要调用付费模型。

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --check-data
python -m unittest discover -s scripts -p test_bird_eval_runner.py
mvn -pl app "-Dtest=SqlWorkflowIntegrationTest,DataScopeRewriterOlistTest,SqliteQueryExecutorTest,BirdSqlOutputParserTest,EvalEndpointRegistrationTest" test
```

C 的付费冒烟需要启动本地 dev 服务、开启评测路由并配置实际模型。从同一 PowerShell 会话启动应用前设置 `$env:SQL_WORKFLOW_CHAT_ENABLED = 'true'` 和 `$env:SQL_WORKFLOW_BIRD_ENABLED = 'true'`，单候选冒烟保持 `SQL_WORKFLOW_MAX_REPAIRS=0`。关闭任一开关并重启即可切回对应的旧路径。将 `$modelLabel` 设为本次已核对的服务商模型标识。标签只用于记录，实际模型由服务端配置决定。

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --db-filter california_schools --max-questions 1 --concurrency 1 --model-label $modelLabel --run-label shared-workflow-smoke
```

E 首轮复测在启动 dev 服务前设置 `SQL_WORKFLOW_BIRD_ENABLED=true` 和 `SQL_WORKFLOW_MAX_REPAIRS=2`。BIRD 工作流默认总预算 110 秒，可通过 `SQL_WORKFLOW_BIRD_TIMEOUT_SECONDS` 配置。四题最多调用模型 12 次，实际调用从 `predictions.jsonl` 和 `evaluation_report.json` 复核。

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --question-ids-file scripts/bird_eval_sets/mini-dev-2026-e-regression.txt --concurrency 1 --model-label $modelLabel --run-label stage-e-regression
```

### 第 217 题定向修复回放

[回放测试](../app/src/test/java/cn/cgy/data/agent/service/bird/BirdRepairReplayTest.java)在 Maven 测试进程内走同一 BIRD Controller、共享工作流和只读 SQLite。首次生成由已留存的失败草稿代替。`offline` 使用固定修复，`online` 仅把工作流生成的修复请求交给真实模型。参考 SQL 只在本地评分时执行。已启动的 DataAgent 无需重启或改配置。这项回放单独记录为修复验证，40 题开发集继续使用正常生成流程。

```powershell
$replayArguments = @(
    '-pl', 'app', '-Dtest=BirdRepairReplayTest',
    "-Dbird.repair.replay.repo=$($PWD.Path)",
    '-Dbird.repair.replay.capture=scripts/report/runs/20261202-013908-843717/predictions.jsonl'
)
mvn @replayArguments '-Dbird.repair.replay.mode=offline' test
# Maven 测试进程取得现有 DEEPSEEK_API_KEY 后，执行一次真实修复
mvn @replayArguments '-Dbird.repair.replay.mode=online' test
```

真实修复验证成功需同时满足以下条件。首稿触发 `SQL_SYNTAX_ERROR`，真实模型调用一次，最终 SQLite 输出命中严格 EX。报告位于 `scripts/report/runs/repair-replay-217-*/repair-replay.json`，保留原运行 ID、草稿、诊断、最终 SQL、停止原因和用量。测试进程从环境读取 `DEEPSEEK_API_KEY`，模型由 `DEEPSEEK_MODEL` 指定，缺省使用 `deepseek-v4-flash`。

### SQL 修复提示的同题对照

2026-12-02 选取第 217、185、429 题，固定历史首稿、问题、evidence、Catalog 版本、诊断和 SQLite 原库。旧提示提供首稿和诊断，新提示把诊断编号、建议与原任务分开，并要求最小修改。每题每版向 `deepseek-flash` 发起一次修复请求，共 6 次。每次输出上限 8,192 Token。返回 SQL 由同一共享工作流校验，并用评测 runner 在原库复算严格 EX。[模型版本](https://api-docs.deepseek.com/quick_start/pricing/)

| 指标 | 旧提示 | 新提示 |
| --- | ---: | ---: |
| 严格 EX | 3/3 | 2/3 |
| 输入 Token | 8,734 | 8,924 |
| 输出 Token | 7,024 | 9,148 |
| 模型响应耗时中位数 | 3.2 秒 | 6.6 秒 |

第 185、429 题的两版结果均命中。两版分别修正 `volley` 列名和 `U-PRO` 的引用，保留题目中的时间、阈值和统计条件。第 217 题的旧提示命中，新提示达到输出上限，服务返回 `finish_reason=length`，截断的 SQL 无法执行。对照结果反映这一输出预算下的表现。

本地记录位于 `scripts/report/runs/repair-prompt-ab-20261202-135803-688447/`，包含两版提示及哈希、返回 SQL、API 用量和逐题复算结果。

第 217 题随后以 12,288 输出 Token 上限做了两次复测，每版各一次。核对提示哈希后沿用原来的首稿、诊断和模型，两版均完整返回，严格 EX 均命中原库参考结果的 3 行。旧版使用 5,013 输出 Token，耗时 28.5 秒。新版使用 7,277 输出 Token，耗时 40.4 秒。新版这次的实际用量低于先前的 8,192 上限，同一提示的两次生成长度存在波动。单题复测结果独立保存在本地 `scripts/report/runs/repair-prompt-ab-217-12288-20261202-141157-325990/comparison.json`。

### F 四题验收

共享工作流的第二候选默认关闭。运行真实模型前启动加载新版代码的 dev 服务，保留 `SQL_WORKFLOW_BIRD_ENABLED=true`，并设置 `SQL_WORKFLOW_SECOND_CANDIDATE_ENABLED=true`。四题最多调用 12 次，实际每题按触发与停止情况计数。报告区分候选、比较和执行错误修复。

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --question-ids-file scripts/bird_eval_sets/mini-dev-2026-f-grain.txt --concurrency 1 --timeout 120 --model-label $modelLabel --run-label stage-f-grain
```

2026-12-02 已用 `deepseek-v4-flash` 完成四题在线验收。四题均确认开关生效，共 6 次调用，输入 8,381 Token，输出 7,482 Token。第 326 题首稿按整条描述计数，第二稿拆分商品并按 `expense_id` 去重。一次模型比较选中第二稿，离线复算结果为 Water 10 条，严格 EX 命中。第二候选和比较共额外使用 2,536 个输入 Token、2,508 个输出 Token。第 320 题首稿用 `COUNT(m.member_id)` 统计会员，首版触发器漏检，最终 EX 未命中。报告保存在本地 `scripts/report/runs/20261202-022815-314558/`。

第 320 题的漏检已补上。遇到单个分组计数时，可把有目录证据的源表主键或非空列计数识别为源行计数。计数目标仍由题面与声明外键共同确认。使用此次保存的线上首稿和固定的专业去重候选在原库回放，工作流触发并直接选中正确候选。这次离线回放独立于四题线上得分。

新版服务重启后，单测第 320 题。真实模型首稿使用 `COUNT(*)`，工作流触发 `ENTITY_GRAIN`，第二稿用 `COUNT(DISTINCT m.major_id)` 返回两个并列学院，各 6 个专业。最终严格 EX 命中。共两次模型调用，第二候选额外使用 958 个输入 Token 和 502 个输出 Token。工作流按粒度证据直接选中第二稿，比较调用为零。报告位于本地 `scripts/report/runs/20261202-023327-271417/`。`COUNT(m.member_id)` 的原始形态以离线回放验证。

用新版触发器只读扫描 E 的 40 条历史首稿。其中 35 条可执行且非空，只有第 320、326 题命中触发条件，两条首稿都错。扫描只检验触发范围，模型调用为零。结果位于本地 `scripts/report/runs/20261202-015529-492668/offline_grain_trigger_scan.json`。

### F 六题新样本验收

固定 16、72、94、154、329、427 六题。第 16 题用参考查询在本地确定合法空结果，第 72 题核对按印刷版本计数，其他题按问题与表结构选入。开发集和留出集没有重叠题号。使用 `deepseek-v4-flash` 与原有 evidence，六题的第二候选开关均为开启。线上首稿、候选池、最终正确题数均为 **4/6**。第二候选触发零次，生成失败零次，模型调用六次，输入 14,026 Token，输出 9,636 Token。[固定题集](../scripts/bird_eval_sets/mini-dev-2026-f-prospective6.txt)

| 题号 | 在线结果与离线定位 |
| --- | --- |
| 16、72、154、427 | 首稿均命中。第 16 题保持合法空结果，第 72 题正确按印刷版本计数。 |
| 94 | 首稿使用大写开头的公会名，数据按小写存储，预测为零行。保持原计数键，只对齐 `watermark` 字面量大小写即可命中 `golgari, 148`。该问题属于值匹配，保留合法空结果路径。 |
| 329 | 首稿按整条采购描述计数，返回七行。拆成单件商品并按采购记录去重后，十行全部命中。题面要求按商品，evidence 定义了商品与记录的关系。旧触发器只读题面，因此漏检。 |

已补上第 329 题的触发依据。题面须明确请求商品，evidence 可补充商品与记录的定义，目录中的多值样本和原 SQL 的分组形态继续提供触发证据。用保存的六条首稿和固定的第 329 题变体离线回放，只有第 329 题触发并直接选中变体。原线上得分独立保存。线上报告及离线复算位于本地 `scripts/report/runs/20261202-023902-613815/`，复跑命令使用 `--question-ids-file scripts/bird_eval_sets/mini-dev-2026-f-prospective6.txt`。

重启后单测第 329 题。真实模型首稿仍按整条描述统计，得到七行。补充 evidence 触发 `LIST_GRAIN`，第二稿拆分商品并按 `expense_id` 去重，十行全部命中严格 EX。选择依据为 `GRAIN_EVIDENCE`，共两次模型调用，无比较调用。第二候选使用 1,301 个输入 Token、1,077 个输出 Token，整题耗时 15.4 秒。单题报告保存在本地 `scripts/report/runs/20261202-024630-349102/`，运行 ID 为 `83b5faf7-3901-48f1-bff3-0f4f5722a0fe`。

### F 第二候选模型对照

用第 320、326、329 题已保存的错误首稿做配对小样本。A 组第二候选使用 `deepseek-v4-flash`，B 组使用 `deepseek-v4-pro`。两组使用同一 Catalog、题目、evidence、提示与执行链。必要的裁决统一由 Flash 执行。报告保留每个配对的候选提示哈希、原首稿运行 ID、候选与最终 EX、裁决次数及用量。每组每题最多一次候选生成和一次裁决，首稿从存档读取，整批最多 12 次真实调用。三题均来自已诊断的回归样本，留出集用于冻结后的验证。[回放测试](../app/src/test/java/cn/cgy/data/agent/service/bird/BirdCandidateModelComparisonTest.java) · [模型别名与版本](https://api-docs.deepseek.com/quick_start/pricing/)

```powershell
$comparisonArgs = @('-pl', 'app', '-Dtest=BirdCandidateModelComparisonTest', "-Dbird.candidate.compare.repo=$($PWD.Path)")
mvn @comparisonArgs '-Dbird.candidate.compare.mode=offline' test
# 从测试进程的本地环境取得已有 DEEPSEEK_API_KEY 后，执行真实配对
mvn @comparisonArgs '-Dbird.candidate.compare.mode=online' test
```

结果写到 `scripts/report/runs/candidate-model-compare-*/comparison.json`。离线预检使用保存的第二候选回放，程序在真实配对前核对三题的触发和参考结果。线上报告中 `realModelCalls` 只计真实请求，首稿回放计在常规工作流轨迹中。现有 dev 服务可继续使用自己的模型配置。

2026-12-02 完成配对，共 10 次真实模型调用。三组候选提示哈希及 Catalog 版本逐题相同，原库独立复算确认下表。按服务商当前文档，本次沿用的 `deepseek-v4-flash` 别名映射到 DeepSeek-V4.1-Flash-1017，`deepseek-v4-pro` 对应 DeepSeek-V4-Pro-0813。[服务商模型版本与单价](https://api-docs.deepseek.com/quick_start/pricing/)

| 回放三个错误首稿 | Flash 候选 | Pro 候选 |
| --- | ---: | ---: |
| 候选 / 最终严格 EX 命中 | 3/3 · 3/3 | 3/3 · 3/3 |
| 第二候选生成 / Flash 裁决 | 3 · 3 | 3 · 1 |
| 候选生成输入 / 输出 Token | 3,583 · 6,383 | 3,742 · 8,489 |
| 裁决输入 / 输出 Token | 3,120 · 843 | 1,169 · 252 |
| 每题耗时中位数，含裁决 | 10.4 秒 | 33.5 秒 |

Pro 在第 320、329 题的候选满足直接选择规则，节省两次 Flash 裁决。两组最终答对同样三题，Pro 耗时中位数更长，且候选模型单价更高。按本次结果将 Flash 用作 F 默认候选模型。该样本由同模型曾成功的回归题组成，扩大后的准确率收益用新的触发样例验证。逐题 SQL、哈希及 Token 明细保存在本地 `scripts/report/runs/candidate-model-compare-2954345390163656367/`。

### F 留出验证

2026-12-02 按原题单运行 20 题，服务使用 `deepseek-v4-flash`、官方 evidence、并发数 3。所有追踪都确认开启第二候选、最多两次修复和 110 秒工作流预算。题单与开发集和 F 验收题互斥。复查早期 Mini-Dev 归档发现第 2、7、76、90 题曾经运行，因此单列归档中未出现的 16 题。[原题单](../scripts/bird_eval_sets/mini-dev-2026-holdout20.txt)

| 统计范围 | 首稿 / 候选池 / 最终正确 | 最终严格 EX | 第二候选触发 | 模型调用 |
| --- | ---: | ---: | ---: | ---: |
| 原定 20 题 | 13 / 13 / 13 | 65.0% | 0 / 20 | 20 |
| 归档未出现的 16 题 | 11 / 11 / 11 | 68.75% | 0 / 16 | 16 |
| 早期归档出现的 4 题 | 2 / 2 / 2 | 50.0% | 0 / 4 | 4 |

全批输入 39,648 Token，输出 57,029 Token，最终 SQL 在预算内执行成功 19 题。第 127 题触及 SQLite 的 30 秒执行预算。`EXPLAIN QUERY PLAN` 显示它对 `users` 执行相关子查询，子查询扫描 `posts`。其余六道错题均可执行。所有题各调用模型一次，候选池与首稿重合。这组题验证了实际触发率和成本，第二候选的收益证据来自另行记录的触发样例。逐题结果与归档拆分见本地 `scripts/report/runs/20261202-025528-300317/holdout_split.json`。

### G 双账号验收

2026-12-02 在独立的 dev 实例上，用两个 Olist 账号分别请求 2017 年月度 GMV 折线图、全年 GMV 和峰值。验收从实际对话的 SSE 事件核对业务查询次数、结果引用、趋势摘要及回答，再下载图表确认返回 PNG。金额按上文的 12 个月基准复算，单位为 BRL。

| 账号 | 月数 | 全年 GMV | 峰值月 | 峰值 GMV | 业务查询 | 图表调用 |
| --- | ---: | ---: | --- | ---: | ---: | ---: |
| `olist_admin`（全国） | 12 | 7,090,569.24 | 2017-11 | 1,172,191.68 | 1 | 1 |
| `olist_se`（东南地区） | 12 | 4,508,820.61 | 2017-11 | 765,979.06 | 1 | 1 |

首次在线运行中，默认完整报告要求 Agent 补月度表，两个账号都重复查询。随后改为按问题提供摘要和图表，明细按需从同一引用读取。首次 SSE 记录位于本地 `scripts/report/runs/g-20261202-124604-711751/`。复测报告、SSE 记录和两张 PNG 位于本地 `scripts/report/runs/g-20261202-125647-453841/`。本次 Maven 打包共 66 项测试，63 项通过，3 项按配置跳过。

| 评测时点 | 建议规模与用途 |
| --- | --- |
| A、B 及日常开发 | 本地数据、固定模型响应、已有预测和离线回放。先验证确定性逻辑 |
| C 完成后 | 两个入口各一次真实调用链。用实际调用数、Token 和单题耗时估算下一批预算 |
| D、E 迭代 | 固定 40 道开发题，使用 `--question-ids-file scripts/bird_eval_sets/mini-dev-2026-dev40.txt`。runner 在完整 500 题预检后使用指定题号，并将题号清单写入 manifest。每轮对比相同题号，记录失败和超时 |
| 方案定型 | 建议另留 20 道未参与选规则的题作一次验证。若修复引入回归或预算超限，保留上一配置。冻结模型、提示词、evidence、Catalog、策略和预算后，对选定方案运行一次完整 SQLite 500 题，并用官方 evaluator 复算 |

第一次跑固定开发集时保存逐题首候选、最终 SQL 与用量，作为后续同题配对的起点。之后每轮在 manifest 写明本轮变更、调用或费用上限。若预计余量不足，停止派发新题并保留已完成记录。样本较小时同时报告多答对和多答错的具体题数。

沿用官方 **DeepSeek-V4.1-Flash，SQLite 61.00% EX** 作外部 model baseline，省去本地裸模型重测。该条目未标 1017，项目实测单列实际模型标识。只有同题、同模型条件下的配对结果用于判断模块收益。报告同时给出完整配置、开发题重叠、费用或 Token、延迟、失败明细，以及 Olist 业务验收记录。[官方基线](https://huggingface.co/datasets/birdsql/bird_mini_dev#baseline-results) · [完整评测与复算步骤](bird-evaluation.md)
