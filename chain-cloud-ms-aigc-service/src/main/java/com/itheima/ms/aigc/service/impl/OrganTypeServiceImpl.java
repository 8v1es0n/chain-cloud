package com.itheima.ms.aigc.service.impl;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.domain.aigc.domain.OrganTypeResponse;
import com.itheima.ms.aigc.feign.AgentServerClient;
import com.itheima.ms.aigc.feign.dto.ChatRequestDTO;
import com.itheima.ms.aigc.properties.RiskControlProperties;
import com.itheima.ms.aigc.service.OrganTypeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrganTypeServiceImpl implements OrganTypeService {

    /**
     * 机构类型识别智能体 ID
     */
    private static final Long ORGAN_TYPE_AGENT_ID = 1005L;

    /**
     * 最低可用置信度阈值
     */
    private static final double MIN_CONFIDENCE = 0.8D;

    private static final String UNKNOWN = "UNKNOWN";
    private static final Set<String> VALID_TYPES = Set.of("OLT", "TLT", "AGENCY", UNKNOWN);

    private final AgentServerClient agentServerClient;
    private final RiskControlProperties riskControlProperties;

    @Override
    public OrganTypeResponse identifyOrganType(String organName) {
        if (!this.riskControlProperties.isOrganTypeEnabled()) {
            log.info("机构类型识别开关已关闭，返回 UNKNOWN，organName={}", organName);
            return fallbackUnknown(organName, "机构类型识别开关已关闭");
        }
        if (StrUtil.isBlank(organName)) {
            log.warn("机构类型识别入参为空，返回 UNKNOWN");
            return fallbackUnknown(organName, "机构名称为空");
        }
        String trimmedName = organName.trim();
        try {
            ChatRequestDTO requestDTO = ChatRequestDTO.builder()
                    .question(trimmedName)
                    .sessionId(AgentServerClient.DEFAULT_SESSION_ID)
                    .userToken(AgentServerClient.DEFAULT_USER_TOKEN)
                    .agentId(ORGAN_TYPE_AGENT_ID)
                    .build();

            log.debug("调用机构类型识别智能体，organName={}", trimmedName);
            String result = this.agentServerClient.chat(requestDTO);
            if (StrUtil.isBlank(result) || !JSONUtil.isTypeJSONObject(result)) {
                log.warn("机构类型识别智能体返回非预期结果，降级 UNKNOWN，result={}", result);
                return fallbackUnknown(trimmedName, "智能体返回非预期结果");
            }

            OrganTypeResponse response = JSONUtil.toBean(result, OrganTypeResponse.class);
            if (ObjectUtil.isEmpty(response)) {
                log.warn("机构类型识别结果解析为空，降级 UNKNOWN，result={}", result);
                return fallbackUnknown(trimmedName, "识别结果解析为空");
            }
            return normalize(response, trimmedName);
        } catch (Exception e) {
            log.error("机构类型识别调用异常，降级 UNKNOWN，organName={}", trimmedName, e);
            return fallbackUnknown(trimmedName, "机构类型识别服务异常");
        }
    }

    private OrganTypeResponse normalize(OrganTypeResponse response, String rawName) {
        String organType = StrUtil.isBlank(response.getOrganType())
                ? UNKNOWN
                : response.getOrganType().trim().toUpperCase();
        double confidence = response.getConfidence() == null ? 0.0D : response.getConfidence();
        boolean suggestReview = Boolean.TRUE.equals(response.getSuggestReview());
        String normalizedName = StrUtil.isBlank(response.getNormalizedName())
                ? rawName
                : response.getNormalizedName().trim();
        String reason = StrUtil.blankToDefault(response.getReason(), "识别完成");

        if (!VALID_TYPES.contains(organType) || confidence < MIN_CONFIDENCE) {
            organType = UNKNOWN;
            suggestReview = true;
        } else if (UNKNOWN.equals(organType)) {
            suggestReview = true;
        }

        return OrganTypeResponse.builder()
                .organType(organType)
                .confidence(confidence)
                .reason(reason)
                .suggestReview(suggestReview)
                .normalizedName(normalizedName)
                .build();
    }

    private OrganTypeResponse fallbackUnknown(String organName, String reason) {
        return OrganTypeResponse.builder()
                .organType(UNKNOWN)
                .confidence(0.0D)
                .reason(reason)
                .suggestReview(Boolean.TRUE)
                .normalizedName(StrUtil.nullToEmpty(organName))
                .build();
    }
}
