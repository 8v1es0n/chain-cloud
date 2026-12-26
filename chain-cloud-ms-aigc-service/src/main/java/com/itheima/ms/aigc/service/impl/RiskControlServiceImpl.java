package com.itheima.ms.aigc.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.api.auth.AuthFeign;
import com.itheima.chaincloud.domain.aigc.domain.RiskLoginResponse;
import com.itheima.chaincloud.domain.aigc.domain.RiskRefreshTokenResponse;
import com.itheima.chaincloud.domain.aigc.enums.RiskLevel;
import com.itheima.chaincloud.domain.auth.domain.LoginRecordDTO;
import com.itheima.ms.aigc.feign.AgentServerClient;
import com.itheima.ms.aigc.feign.dto.ChatRequestDTO;
import com.itheima.ms.aigc.service.RiskControlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RiskControlServiceImpl implements RiskControlService {

    /**
     * 登录风控智能体 ID
     */
    private static final Long RISK_LOGIN_AGENT_ID = 1001L;

    private final AuthFeign authFeign;
    private final AgentServerClient agentServerClient;

    @Override
    public RiskLoginResponse assessLoginRisk(String account, Integer userType, String loginIp, String deviceInfo) {
        try {
            // 1. 查询最近 10 条历史登录记录
            List<LoginRecordDTO> recordList = this.authFeign.queryRecordList(account, userType);
            if (CollUtil.isEmpty(recordList)) {
                log.info("账号暂无历史登录记录，判定为中风险需验证码校验，account={}, userType={}", account, userType);
                return RiskLoginResponse.builder()
                        .riskLevel(RiskLevel.MEDIUM)
                        .needCaptcha(true)
                        .reason("首次登录或无历史登录记录，需进行验证码校验")
                        .build();
            }
            String recordJson = JSONUtil.toJsonStr(recordList);

            // 2. 组装风控评估问题并构建请求体
            String question = StrUtil.format(
                    "评估账号：{}，用户类型：{}，当前登录IP：{}，当前设备信息：{}，最近登录信息：{}",
                    account, userType, loginIp, deviceInfo, recordJson
            );
            ChatRequestDTO requestDTO = ChatRequestDTO.builder()
                    .question(question)
                    .sessionId(AgentServerClient.DEFAULT_SESSION_ID)
                    .userToken(AgentServerClient.DEFAULT_USER_TOKEN)
                    .agentId(RISK_LOGIN_AGENT_ID)
                    .build();

            // 3. 调用 chain-cloud-agent-server 登录风控智能体
            log.debug("调用登录风控智能体，account={}, userType={}, loginIp={}", account, userType, loginIp);
            String result = this.agentServerClient.chat(requestDTO);
            if (StrUtil.isBlank(result) || !JSONUtil.isTypeJSONObject(result)) {
                log.warn("登录风控智能体返回非预期结果，降级为需要验证码校验，result={}", result);
                return fallbackRiskResponse("风控服务返回异常，需进行验证码校验");
            }

            // 4. 解析风控评估结果
            RiskLoginResponse response = JSONUtil.toBean(result, RiskLoginResponse.class);
            if (ObjectUtil.isEmpty(response) || ObjectUtil.isEmpty(response.getRiskLevel())) {
                log.warn("登录风控结果解析缺失关键字段，降级为需要验证码校验，result={}", result);
                return fallbackRiskResponse("风控结果解析异常，需进行验证码校验");
            }
            return response;
        } catch (Exception e) {
            log.error("登录风控评估异常，降级为需要验证码校验，account={}, userType={}, loginIp={}", account, userType, loginIp, e);
            return fallbackRiskResponse("风控服务异常，需进行验证码校验");
        }
    }

    @Override
    public RiskRefreshTokenResponse assessRefreshTokenRisk(String body) {
        return null;
    }

    private RiskLoginResponse fallbackRiskResponse(String reason) {
        return RiskLoginResponse.builder()
                .riskLevel(RiskLevel.MEDIUM)
                .needCaptcha(true)
                .reason(reason)
                .build();
    }
}
