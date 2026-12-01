package cn.cgy.data.agent.service;

import cn.cgy.data.agent.controller.AgentEvalController;
import cn.cgy.data.agent.controller.BirdEvalController;
import cn.cgy.data.agent.service.bird.BirdEvalService;
import cn.cgy.data.agent.service.eval.AgentDiagnoseService;
import cn.cgy.data.agent.service.eval.AgentEvalJudgeService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class EvalEndpointRegistrationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(AgentEvalJudgeService.class, () -> mock(AgentEvalJudgeService.class))
            .withBean(AgentDiagnoseService.class, () -> mock(AgentDiagnoseService.class))
            .withBean(BirdEvalService.class, () -> mock(BirdEvalService.class))
            .withUserConfiguration(AgentEvalController.class, BirdEvalController.class);

    @Test
    void evalEndpointsAreAbsentWithoutDevProfile() {
        runner.withPropertyValues("data-agent.eval.enabled=true").run(context -> {
            assertThat(context).doesNotHaveBean(AgentEvalController.class);
            assertThat(context).doesNotHaveBean(BirdEvalController.class);
        });
    }

    @Test
    void evalEndpointsNeedExplicitSwitchInDev() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(AgentEvalController.class);
                    assertThat(context).doesNotHaveBean(BirdEvalController.class);
                });
    }

    @Test
    void evalEndpointsAreAvailableForLocalDev() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
                .withPropertyValues("data-agent.eval.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(AgentEvalController.class);
                    assertThat(context).hasSingleBean(BirdEvalController.class);
                });
    }
}
