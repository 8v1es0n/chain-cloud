package com.itheima.ms.web.customer.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.ObjectUtil;
import com.itheima.chaincloud.api.aigc.AIGCFeign;
import com.itheima.chaincloud.domain.aigc.domain.ComputeCarriageResponse;
import com.itheima.ms.web.customer.service.CarriageService;
import com.itheima.ms.web.customer.vo.carriage.CarriageComputeResponseVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CarriageServiceImpl implements CarriageService {

    private final AIGCFeign aigcFeign;

    @Override
    public CarriageComputeResponseVO compute(String question) {
        ComputeCarriageResponse response = this.aigcFeign.computeCarriage(question);
        if (ObjectUtil.isEmpty(response)) {
            CarriageComputeResponseVO vo = new CarriageComputeResponseVO();
            vo.setInfo("运费计算服务返回为空，请稍后重试");
            return vo;
        }
        return BeanUtil.toBean(response, CarriageComputeResponseVO.class);
    }
}
