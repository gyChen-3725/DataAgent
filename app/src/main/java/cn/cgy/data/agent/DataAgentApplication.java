package cn.cgy.data.agent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * DataAgent 启动类。
 * <p>
 * 基于 AgentScope 的豆豆智能助手。
 */
@SpringBootApplication
@MapperScan({
        "cn.cgy.data.agent.mapper",
        "cn.cgy.data.agent.sys.mapper"
})
@EnableScheduling
public class DataAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(DataAgentApplication.class, args);
    }
}
