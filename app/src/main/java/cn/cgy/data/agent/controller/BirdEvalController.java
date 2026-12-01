package cn.cgy.data.agent.controller;

import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.domain.dto.BirdEvalResponse;
import cn.cgy.data.agent.service.bird.BirdEvalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * BIRD Dev 本地评测入口。
 * <p>
 * 仅本地 Python runner 调用，不走业务鉴权。生产环境请勿暴露此接口。
 */
@Slf4j
@RestController
@Profile("dev")
@ConditionalOnProperty(name = "data-agent.eval.enabled", havingValue = "true")
@RequestMapping("/bird/eval")
@RequiredArgsConstructor
public class BirdEvalController {

    private final BirdEvalService birdEvalService;

    /**
     * 单题评测（agent 模式）
     */
    @PostMapping("/question")
    public BirdEvalResponse question(@RequestBody BirdEvalRequest request) {
        log.info("[bird-eval] /bird/eval/question | questionId={} dbId={}",
                request.questionId(), request.dbId());
        return birdEvalService.evalQuestion(request);
    }

    /**
     * 单题无工具基线：直接 ChatModel 生成 SQL，用于对比 ReactAgent 增益。
     */
    @PostMapping("/baseline")
    public BirdEvalResponse baseline(@RequestBody BirdEvalRequest request) {
        log.info("[bird-eval] /bird/eval/baseline | questionId={} dbId={}",
                request.questionId(), request.dbId());
        return birdEvalService.evalBaseline(request);
    }
}
