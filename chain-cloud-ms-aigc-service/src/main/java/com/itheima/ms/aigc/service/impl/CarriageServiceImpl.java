package com.itheima.ms.aigc.service.impl;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.domain.aigc.domain.ComputeCarriageResponse;
import com.itheima.ms.aigc.feign.AgentServerClient;
import com.itheima.ms.aigc.feign.dto.ChatRequestDTO;
import com.itheima.ms.aigc.properties.RiskControlProperties;
import com.itheima.ms.aigc.service.CarriageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CarriageServiceImpl implements CarriageService {

    /**
     * AI 算运费智能体 ID
     */
    private static final Long COMPUTE_CARRIAGE_AGENT_ID = 1003L;

    private final AgentServerClient agentServerClient;
    private final RiskControlProperties riskControlProperties;

    @Override
    public ComputeCarriageResponse computeCarriage(String question) {
        if (!this.riskControlProperties.isCarriageEnabled()) {
            log.info("AI算运费开关已关闭，question={}", question);
            return fallbackResponse("AI算运费功能暂未开启，请稍后再试");
        }
        if (StrUtil.isBlank(question)) {
            log.warn("AI算运费入参为空");
            return fallbackResponse("请输入寄件城市、收件城市及包裹重量等信息");
        }
        try {
            ChatRequestDTO requestDTO = ChatRequestDTO.builder()
                    .question(question)
                    .sessionId(AgentServerClient.DEFAULT_SESSION_ID)
                    .userToken(AgentServerClient.DEFAULT_USER_TOKEN)
                    .agentId(COMPUTE_CARRIAGE_AGENT_ID)
                    .build();

            log.debug("调用AI算运费智能体，question={}", question);
            String result = this.agentServerClient.chat(requestDTO);
            if (StrUtil.isBlank(result) || !JSONUtil.isTypeJSONObject(result)) {
                log.warn("AI算运费智能体返回非预期结果，result={}", result);
                return fallbackResponse("运费计算服务返回异常，请稍后重试");
            }

            ComputeCarriageResponse response = JSONUtil.toBean(result, ComputeCarriageResponse.class);
            if (ObjectUtil.isEmpty(response)) {
                log.warn("AI算运费结果解析为空，result={}", result);
                return fallbackResponse("运费计算结果解析异常，请稍后重试");
            }
            return response;
        } catch (Exception e) {
            log.error("AI算运费异常，question={}", question, e);
            return fallbackResponse("运费计算服务异常，请稍后重试");
        }
    }

    private ComputeCarriageResponse fallbackResponse(String info) {
        return ComputeCarriageResponse.builder()
                .info(info)
                .build();
    }
}
