package com.itheima.ms.carriage.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.itheima.chaincloud.api.base.common.AreaFeign;
import com.itheima.chaincloud.common.exception.CCException;
import com.itheima.chaincloud.domain.base.basic.AreaDTO;
import com.itheima.chaincloud.domain.carriage.constant.CarriageConstant;
import com.itheima.chaincloud.domain.carriage.domain.CarriageDTO;
import com.itheima.chaincloud.domain.carriage.domain.WaybillDTO;
import com.itheima.ms.carriage.entity.CarriageEntity;
import com.itheima.ms.carriage.enums.CarriageExceptionEnum;
import com.itheima.ms.carriage.handler.*;
import com.itheima.ms.carriage.service.impl.CarriageServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CarriageComputeTest {

    @Mock
    private CarriageService mockCarriageService;

    @Mock
    private AreaFeign areaFeign;

    private CarriageChainHandler chainHandler;
    private CarriageServiceImpl carriageService;

    @BeforeEach
    void setUp() {
        SameCityChainHandler sameCityHandler = new SameCityChainHandler();
        ReflectionTestUtils.setField(sameCityHandler, "carriageService", mockCarriageService);

        SameProvinceChainHandler sameProvinceHandler = new SameProvinceChainHandler();
        ReflectionTestUtils.setField(sameProvinceHandler, "carriageService", mockCarriageService);
        ReflectionTestUtils.setField(sameProvinceHandler, "areaFeign", areaFeign);

        EconomicZoneChainHandler economicZoneHandler = new EconomicZoneChainHandler();
        ReflectionTestUtils.setField(economicZoneHandler, "carriageService", mockCarriageService);
        ReflectionTestUtils.setField(economicZoneHandler, "areaFeign", areaFeign);

        TransProvinceChainHandler transProvinceHandler = new TransProvinceChainHandler();
        ReflectionTestUtils.setField(transProvinceHandler, "carriageService", mockCarriageService);

        chainHandler = new CarriageChainHandler();
        ReflectionTestUtils.setField(chainHandler, "chainHandlers",
                Arrays.asList(sameCityHandler, sameProvinceHandler, economicZoneHandler, transProvinceHandler));
        ReflectionTestUtils.invokeMethod(chainHandler, "constructChain");

        carriageService = new CarriageServiceImpl();
        ReflectionTestUtils.setField(carriageService, "carriageChainHandler", chainHandler);
    }

    private CarriageEntity buildTemplate(Integer templateType, String associatedCity,
                                         double firstWeight, double continuousWeight, int lightThrowing) {
        CarriageEntity entity = new CarriageEntity();
        entity.setId((long) templateType);
        entity.setTemplateType(templateType);
        entity.setTransportType(CarriageConstant.REGULAR_FAST);
        entity.setAssociatedCity(associatedCity);
        entity.setFirstWeight(firstWeight);
        entity.setContinuousWeight(continuousWeight);
        entity.setLightThrowingCoefficient(lightThrowing);
        return entity;
    }

    @Test
    void testSameCityTemplateAndUnder1Kg() {
        CarriageEntity sameCity = buildTemplate(CarriageConstant.SAME_CITY, "1", 12.0, 2.0, 12000);
        when(mockCarriageService.findByTemplateType(CarriageConstant.SAME_CITY)).thenReturn(sameCity);

        WaybillDTO waybill = WaybillDTO.builder()
                .senderCityId(100L)
                .receiverCityId(100L)
                .weight(0.3)
                .build();

        CarriageDTO result = carriageService.compute(waybill);
        assertEquals(CarriageConstant.SAME_CITY, result.getTemplateType());
        assertEquals(1.0, result.getComputeWeight());
        assertEquals(12.0, result.getExpense());
    }

    @Test
    void testSameProvinceTemplateAndUnder10Kg() {
        CarriageEntity sameProvince = buildTemplate(CarriageConstant.SAME_PROVINCE, "1", 12.0, 3.33, 8000);
        when(areaFeign.get(101L)).thenReturn(AreaDTO.builder().id(101L).parentId(167904L).build());
        when(areaFeign.get(102L)).thenReturn(AreaDTO.builder().id(102L).parentId(167904L).build());
        when(mockCarriageService.findByTemplateType(CarriageConstant.SAME_PROVINCE)).thenReturn(sameProvince);

        WaybillDTO waybill = WaybillDTO.builder()
                .senderCityId(101L)
                .receiverCityId(102L)
                .weight(2.34)
                .build();

        CarriageDTO result = carriageService.compute(waybill);
        assertEquals(CarriageConstant.SAME_PROVINCE, result.getTemplateType());
        assertEquals(2.3, result.getComputeWeight());
        // 12.0 + (2.3 - 1.0) * 3.33 = 16.329 -> 16.33
        assertEquals(16.33, result.getExpense());
    }

    @Test
    void testEconomicZoneJzsTemplateAndVolumeWeight() {
        // 江浙沪：江苏(167904L) -> 上海(161792L)
        CarriageEntity jzsTemplate = buildTemplate(CarriageConstant.ECONOMIC_ZONE, "2,3", 15.0, 5.0, 6000);
        when(areaFeign.get(201L)).thenReturn(AreaDTO.builder().id(201L).parentId(167904L).build());
        when(areaFeign.get(202L)).thenReturn(AreaDTO.builder().id(202L).parentId(161792L).build());
        when(mockCarriageService.list(any(Wrapper.class))).thenReturn(Collections.singletonList(jzsTemplate));

        // 体积 = 50 * 40 * 30 = 60000 cm^3, 轻抛系数 = 6000 -> 体积重 = 10.0kg > 实际重 2.0kg
        WaybillDTO waybill = WaybillDTO.builder()
                .senderCityId(201L)
                .receiverCityId(202L)
                .weight(2.0)
                .measureLong(50)
                .measureWidth(40)
                .measureHigh(30)
                .build();

        CarriageDTO result = carriageService.compute(waybill);
        assertEquals(CarriageConstant.ECONOMIC_ZONE, result.getTemplateType());
        assertEquals(10.0, result.getComputeWeight());
        // 15.0 + (10.0 - 1.0) * 5.0 = 60.0
        assertEquals(60.0, result.getExpense());
    }

    @Test
    void testEconomicZoneFallbackToTransProvinceWhenNotConfigured() {
        // 京津冀：北京(1L) -> 天津(7362L)，但数据库未配置经济区模板 -> 自动降级跨省寄
        CarriageEntity transProvince = buildTemplate(CarriageConstant.TRANS_PROVINCE, "1", 20.0, 8.0, 12000);
        when(areaFeign.get(301L)).thenReturn(AreaDTO.builder().id(301L).parentId(1L).build());
        when(areaFeign.get(302L)).thenReturn(AreaDTO.builder().id(302L).parentId(7362L).build());
        when(mockCarriageService.list(any(Wrapper.class))).thenReturn(Collections.emptyList());
        when(mockCarriageService.findByTemplateType(CarriageConstant.TRANS_PROVINCE)).thenReturn(transProvince);

        WaybillDTO waybill = WaybillDTO.builder()
                .senderCityId(301L)
                .receiverCityId(302L)
                .weight(3.0)
                .build();

        CarriageDTO result = carriageService.compute(waybill);
        assertEquals(CarriageConstant.TRANS_PROVINCE, result.getTemplateType());
        assertEquals(3.0, result.getComputeWeight());
        assertEquals(36.0, result.getExpense());
    }

    @Test
    void testBetween10And100KgRoundingRules() {
        CarriageEntity sameCity = buildTemplate(CarriageConstant.SAME_CITY, "1", 10.0, 2.0, 12000);
        when(mockCarriageService.findByTemplateType(CarriageConstant.SAME_CITY)).thenReturn(sameCity);

        // 10.04 -> 10.0 -> 10.0
        assertEquals(10.0, computeSameCityWeight(10.04));
        // 10.05 -> 10.1 -> 10.5
        assertEquals(10.5, computeSameCityWeight(10.05));
        // 10.44 -> 10.4 -> 10.5
        assertEquals(10.5, computeSameCityWeight(10.44));
        // 10.50 -> 10.5 -> 10.5
        assertEquals(10.5, computeSameCityWeight(10.50));
        // 10.54 -> 10.5 -> 10.5
        assertEquals(10.5, computeSameCityWeight(10.54));
        // 10.55 -> 10.6 -> 11.0
        assertEquals(11.0, computeSameCityWeight(10.55));
        // 99.6 -> 99.6 -> 100.0
        assertEquals(100.0, computeSameCityWeight(99.6));
    }

    @Test
    void testOver100KgRoundingRules() {
        CarriageEntity sameCity = buildTemplate(CarriageConstant.SAME_CITY, "1", 10.0, 2.0, 12000);
        when(mockCarriageService.findByTemplateType(CarriageConstant.SAME_CITY)).thenReturn(sameCity);

        assertEquals(100.0, computeSameCityWeight(100.4));
        assertEquals(101.0, computeSameCityWeight(100.5));
    }

    @Test
    void testTemplateNotFoundThrowsException() {
        when(areaFeign.get(401L)).thenReturn(AreaDTO.builder().id(401L).parentId(1L).build());
        when(areaFeign.get(402L)).thenReturn(AreaDTO.builder().id(402L).parentId(161792L).build());
        when(mockCarriageService.findByTemplateType(CarriageConstant.TRANS_PROVINCE)).thenReturn(null);

        WaybillDTO waybill = WaybillDTO.builder()
                .senderCityId(401L)
                .receiverCityId(402L)
                .weight(5.0)
                .build();

        CCException ex = assertThrows(CCException.class, () -> carriageService.compute(waybill));
        assertEquals(CarriageExceptionEnum.NOT_FOUND.getCode(), ex.getCode());
    }

    private double computeSameCityWeight(double weight) {
        WaybillDTO waybill = WaybillDTO.builder()
                .senderCityId(100L)
                .receiverCityId(100L)
                .weight(weight)
                .build();
        return carriageService.compute(waybill).getComputeWeight();
    }
}
