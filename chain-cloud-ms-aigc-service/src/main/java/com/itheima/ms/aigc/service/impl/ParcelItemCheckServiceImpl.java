package com.itheima.ms.aigc.service.impl;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.domain.aigc.domain.ParcelItemCheckResponse;
import com.itheima.ms.aigc.feign.AgentServerClient;
import com.itheima.ms.aigc.feign.dto.ChatRequestDTO;
import com.itheima.ms.aigc.properties.RiskControlProperties;
import com.itheima.ms.aigc.service.ParcelItemCheckService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ParcelItemCheckServiceImpl implements ParcelItemCheckService {

    /**
     * 包裹物品校验智能体 ID
     */
    private static final Long PARCEL_ITEM_CHECK_AGENT_ID = 1004L;

    private final AgentServerClient agentServerClient;
    private final RiskControlProperties riskControlProperties;

    @Override
    public ParcelItemCheckResponse checkItem(String itemName) {
        if (!this.riskControlProperties.isParcelItemCheckEnabled()) {
            log.info("包裹物品检测开关已关闭，默认放行，itemName={}", itemName);
            return fallbackPass(itemName, "包裹物品检测开关已关闭，默认放行");
        }
        if (StrUtil.isBlank(itemName)) {
            log.warn("包裹物品检测入参为空，默认放行");
            return fallbackPass(itemName, "物品名称为空，跳过检测");
        }
        try {
            ChatRequestDTO requestDTO = ChatRequestDTO.builder()
                    .question(itemName.trim())
                    .sessionId(AgentServerClient.DEFAULT_SESSION_ID)
                    .userToken(AgentServerClient.DEFAULT_USER_TOKEN)
                    .agentId(PARCEL_ITEM_CHECK_AGENT_ID)
                    .build();

            log.debug("调用包裹物品检测智能体，itemName={}", itemName);
            String result = this.agentServerClient.chat(requestDTO);
            if (StrUtil.isBlank(result) || !JSONUtil.isTypeJSONObject(result)) {
                log.warn("包裹物品检测智能体返回非预期结果，放行降级，result={}", result);
                return fallbackPass(itemName, "物品检测服务返回非预期结果，放行降级");
            }

            ParcelItemCheckResponse response = JSONUtil.toBean(result, ParcelItemCheckResponse.class);
            if (ObjectUtil.isEmpty(response)) {
                log.warn("包裹物品检测结果解析为空，放行降级，result={}", result);
                return fallbackPass(itemName, "物品检测结果解析为空，放行降级");
            }
            return response;
        } catch (Exception e) {
            log.error("包裹物品检测调用异常，放行降级，itemName={}", itemName, e);
            return fallbackPass(itemName, "物品检测服务异常，放行降级");
        }
    }

    private ParcelItemCheckResponse fallbackPass(String itemName, String reason) {
        return ParcelItemCheckResponse.builder()
                .itemName(itemName)
                .isProhibited(Boolean.FALSE)
                .reason(reason)
                .build();
    }
}
