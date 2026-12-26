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
import com.itheima.ms.aigc.properties.RiskControlProperties;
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

    /**
     * 刷新 Token 风控智能体 ID
     */
    private static final Long RISK_REFRESH_TOKEN_AGENT_ID = 1002L;

    private final AuthFeign authFeign;
    private final AgentServerClient agentServerClient;
    private final RiskControlProperties riskControlProperties;

    @Override
    public RiskLoginResponse assessLoginRisk(String account, Integer userType, String loginIp, String deviceInfo) {
        if (!this.riskControlProperties.isLoginEnabled()) {
            log.info("登录风控开关已关闭，默认放行，account={}, userType={}", account, userType);
            return RiskLoginResponse.builder()
                    .riskLevel(RiskLevel.LOW)
                    .needCaptcha(false)
                    .reason("登录风控开关已关闭，默认放行")
                    .build();
        }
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
        if (!this.riskControlProperties.isRefreshTokenEnabled()) {
            log.info("刷新Token风控开关已关闭，默认放行");
            return RiskRefreshTokenResponse.builder()
                    .riskLevel(RiskLevel.LOW)
                    .riskScore(0.0)
                    .reason("刷新Token风控开关已关闭，默认放行")
                    .build();
        }
        if (StrUtil.isBlank(body)) {
            log.warn("刷新Token风控评估入参为空，安全优先降级为高风险");
            return fallbackRefreshTokenRiskResponse("风控评估入参为空，拒绝刷新");
        }
        try {
            // 1. 构建请求体，调用 1002 刷新 Token 风控智能体
            ChatRequestDTO requestDTO = ChatRequestDTO.builder()
                    .question("分析 refresh_token 风险：" + body)
                    .sessionId(AgentServerClient.DEFAULT_SESSION_ID)
                    .userToken(AgentServerClient.DEFAULT_USER_TOKEN)
                    .agentId(RISK_REFRESH_TOKEN_AGENT_ID)
                    .build();

            log.debug("调用刷新Token风控智能体，body={}", body);
            String result = this.agentServerClient.chat(requestDTO);
            if (StrUtil.isBlank(result) || !JSONUtil.isTypeJSONObject(result)) {
                log.warn("刷新Token风控智能体返回非预期结果，安全优先降级为高风险，result={}", result);
                return fallbackRefreshTokenRiskResponse("风控服务返回异常，拒绝刷新");
            }

            // 2. 解析风控评估结果
            RiskRefreshTokenResponse response = JSONUtil.toBean(result, RiskRefreshTokenResponse.class);
            if (ObjectUtil.isEmpty(response) || ObjectUtil.isEmpty(response.getRiskLevel())) {
                log.warn("刷新Token风控结果解析缺失关键字段，安全优先降级为高风险，result={}", result);
                return fallbackRefreshTokenRiskResponse("风控结果解析异常，拒绝刷新");
            }
            return response;
        } catch (Exception e) {
            log.error("刷新Token风控评估异常，安全优先降级为高风险", e);
            return fallbackRefreshTokenRiskResponse("风控服务异常，拒绝刷新");
        }
    }

    private RiskLoginResponse fallbackRiskResponse(String reason) {
        return RiskLoginResponse.builder()
                .riskLevel(RiskLevel.MEDIUM)
                .needCaptcha(true)
                .reason(reason)
                .build();
    }

    private RiskRefreshTokenResponse fallbackRefreshTokenRiskResponse(String reason) {
        return RiskRefreshTokenResponse.builder()
                .riskLevel(RiskLevel.HIGH)
                .riskScore(1.0)
                .reason(reason)
                .build();
    }
}
