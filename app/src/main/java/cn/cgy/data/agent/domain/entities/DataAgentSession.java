package cn.cgy.data.agent.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * data_agent_session 表实体。
 *
 * <p>按 conversation_id + state_key 组织；聊天事件以 chat_timeline 状态键保存，
 * state_data 为事件 JSON。
 */
@Data
@TableName("data_agent_session")
public class DataAgentSession implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("conversation_id")
    private String conversationId;

    @TableField("session_id")
    private String sessionId;

    @TableField("state_key")
    private String stateKey;

    @TableField("item_index")
    private Integer itemIndex;

    @TableField("state_data")
    private String stateData;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
