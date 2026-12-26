package com.itheima.ms.carriage.handler;

import com.itheima.chaincloud.domain.carriage.constant.CarriageConstant;
import com.itheima.chaincloud.domain.carriage.domain.WaybillDTO;
import com.itheima.ms.carriage.entity.CarriageEntity;
import com.itheima.ms.carriage.service.CarriageService;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 跨省寄运费模板处理器
 */
@Order(400)
@Component
public class TransProvinceChainHandler extends AbstractCarriageChainHandler {

    @Resource
    private CarriageService carriageService;

    @Override
    public CarriageEntity doHandler(WaybillDTO waybillDTO) {
        CarriageEntity carriageEntity = this.carriageService.findByTemplateType(CarriageConstant.TRANS_PROVINCE);
        return doNextHandler(waybillDTO, carriageEntity);
    }
}
