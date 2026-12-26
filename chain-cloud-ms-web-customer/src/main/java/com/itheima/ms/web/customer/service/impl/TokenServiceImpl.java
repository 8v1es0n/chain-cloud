package com.itheima.ms.web.customer.service.impl;

import cn.hutool.core.date.DateField;
import cn.hutool.core.map.MapUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.api.aigc.AIGCFeign;
import com.itheima.chaincloud.common.constant.Constants;
import com.itheima.chaincloud.common.util.HttpUtil;
import com.itheima.chaincloud.common.util.JwtUtils;
import com.itheima.chaincloud.common.util.ObjectUtil;
import com.itheima.chaincloud.common.util.StrUtil;
import com.itheima.chaincloud.domain.aigc.domain.RiskRefreshTokenResponse;
import com.itheima.chaincloud.domain.aigc.enums.RiskLevel;
import com.itheima.ms.web.customer.bean.LoginInfo;
import com.itheima.ms.web.customer.properties.JwtProperties;
import com.itheima.ms.web.customer.service.MemberService;
import com.itheima.ms.web.customer.service.TokenService;
import com.itheima.ms.web.customer.vo.user.UserLoginVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.Duration;
import java.util.Map;

@Slf4j
@Service
public class TokenServiceImpl implements TokenService {

    public static final String REDIS_REFRESH_TOKEN_PREFIX = "CC_CUSTOMER_REFRESH_TOKEN_";
    @Resource
    private JwtProperties jwtProperties;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private MemberService memberService;
    @Resource
    private AIGCFeign aigcFeign;

    public String createAccessToken(Map<String, Object> claims) {
        //生成短令牌的有效期时间单位为：分钟
        return JwtUtils.createToken(claims, jwtProperties.getPrivateKey(), jwtProperties.getAccessTtl(), DateField.MINUTE);
    }

    @Override
    public String createRefreshToken(Map<String, Object> claims) {
        //生成长令牌的有效期时间单位为：小时
        Integer ttl = jwtProperties.getRefreshTtl();
        String refreshToken = JwtUtils.createToken(claims, jwtProperties.getPrivateKey(), ttl);

        //长令牌只能使用一次，需要将其存储到redis中，变成有状态的
        String redisKey = this.getRedisRefreshToken(refreshToken);
        this.stringRedisTemplate.opsForValue().set(redisKey, refreshToken, Duration.ofHours(ttl));
        return refreshToken;
    }

    private String getRedisRefreshToken(String refreshToken) {
        //md5是为了缩短key的长度
        return REDIS_REFRESH_TOKEN_PREFIX + SecureUtil.md5(refreshToken);
    }

    @Override
    public UserLoginVO refreshToken(String refreshToken) {
        if (StrUtil.isEmpty(refreshToken)) {
            return null;
        }

        Map<String, Object> originClaims = JwtUtils.checkToken(refreshToken, this.jwtProperties.getPublicKey());
        if (ObjectUtil.isEmpty(originClaims)) {
            //token无效
            return null;
        }

        //通过redis校验，原token是否使用过，来确保token只能使用一次
        String redisKey = this.getRedisRefreshToken(refreshToken);
        Boolean bool = this.stringRedisTemplate.hasKey(redisKey);
        if (ObjectUtil.notEqual(bool, Boolean.TRUE)) {
            //原token过期或已经使用过
            return null;
        }

        // 从claims中获取用户id
        var userId = MapUtil.getLong(originClaims, Constants.GATEWAY.USER_ID);

        // 刷新前进行 AI 风控评估（安全优先：无登录信息、风控异常或结果为中/高风险时，作废原 refreshToken 并拒绝刷新）
        if (!this.checkRefreshTokenRisk(userId)) {
            this.stringRedisTemplate.delete(redisKey);
            return null;
        }

        // 更新用户登录信息
        this.memberService.updateLoginInfo(userId);

        //删除原token
        this.stringRedisTemplate.delete(redisKey);

        //重新生成长短令牌
        String newRefreshToken = this.createRefreshToken(originClaims);
        String accessToken = this.createAccessToken(originClaims);

        return UserLoginVO.builder()
                .accessToken(accessToken)
                .refreshToken(newRefreshToken)
                .build();
    }

    /**
     * 校验刷新 Token 风险，仅 LOW 风险允许刷新；中/高风险、缺失登录信息或服务异常均拒绝
     *
     * @param userId 用户 id
     * @return true-允许刷新，false-拒绝刷新
     */
    private boolean checkRefreshTokenRisk(Long userId) {
        LoginInfo loginInfo = this.memberService.getLoginInfo(userId);
        if (ObjectUtil.isEmpty(loginInfo) || StrUtil.isBlank(loginInfo.getLoginIP())) {
            log.warn("未查询到用户登录信息，安全优先拒绝刷新token，userId={}", userId);
            return false;
        }

        // 填充本次请求的刷新 IP 与设备信息（保留上次的 lastRefreshTime 和 refreshCount 供风控评估）
        loginInfo.setRefreshIP(HttpUtil.getClientIp());
        loginInfo.setRefreshDeviceInfo(HttpUtil.getDeviceInfo());

        try {
            RiskRefreshTokenResponse riskResponse = this.aigcFeign.assessRefreshTokenRisk(JSONUtil.toJsonStr(loginInfo));
            if (ObjectUtil.isEmpty(riskResponse) || riskResponse.getRiskLevel() != RiskLevel.LOW) {
                log.warn("刷新token风控未通过，拒绝刷新，userId={}, riskLevel={}, riskScore={}, reason={}",
                        userId,
                        ObjectUtil.isEmpty(riskResponse) ? null : riskResponse.getRiskLevel(),
                        ObjectUtil.isEmpty(riskResponse) ? null : riskResponse.getRiskScore(),
                        ObjectUtil.isEmpty(riskResponse) ? "风控返回为空" : riskResponse.getReason());
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("调用刷新token风控服务异常，安全优先拒绝刷新，userId={}", userId, e);
            return false;
        }
    }

}
