package com.itheima.ms.carriage.service.impl;

import cn.hutool.core.collection.CollStreamUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.stream.StreamUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.itheima.chaincloud.common.exception.CCException;
import com.itheima.chaincloud.common.util.ObjectUtil;
import com.itheima.chaincloud.common.util.StrUtil;
import com.itheima.chaincloud.domain.carriage.constant.CarriageConstant;
import com.itheima.chaincloud.domain.carriage.domain.CarriageDTO;
import com.itheima.chaincloud.domain.carriage.domain.WaybillDTO;
import com.itheima.ms.carriage.entity.CarriageEntity;
import com.itheima.ms.carriage.enums.CarriageExceptionEnum;
import com.itheima.ms.carriage.handler.CarriageChainHandler;
import com.itheima.ms.carriage.mapper.CarriageMapper;
import com.itheima.ms.carriage.service.CarriageService;
import com.itheima.ms.carriage.utils.CarriageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class CarriageServiceImpl extends ServiceImpl<CarriageMapper, CarriageEntity> implements CarriageService {

    @Resource
    private CarriageChainHandler carriageChainHandler;

    @Override
    public List<CarriageDTO> findAll() {
        // 构造查询条件
        LambdaQueryWrapper<CarriageEntity> queryWrapper = Wrappers.<CarriageEntity>lambdaQuery()
                //按创建时间倒序
                .orderByDesc(CarriageEntity::getCreated);
        // 查询数据库
        List<CarriageEntity> list = super.list(queryWrapper);

        //转化对象，返回集合数据
        return CollStreamUtil.toList(list, CarriageUtils::toDTO);
    }

    @Override
    public CarriageDTO saveOrUpdate(CarriageDTO carriageDto) {
        //1. 设置查询条件，查询运费模板列表
        LambdaQueryWrapper<CarriageEntity> queryWrapper = Wrappers.<CarriageEntity>lambdaQuery()
                .eq(CarriageEntity::getTemplateType, carriageDto.getTemplateType())
                .eq(CarriageEntity::getTransportType, CarriageConstant.REGULAR_FAST);
        List<CarriageEntity> list = super.list(queryWrapper);

        //2. 判断是否为经济区互寄，如果不是，需要进一步的判断是否重复，如果是，需要判断关联城市是否重复
        if (ObjectUtil.notEqual(carriageDto.getTemplateType(), CarriageConstant.ECONOMIC_ZONE)) {
            if (CollUtil.isNotEmpty(list) && ObjectUtil.isEmpty(carriageDto.getId())) {
                //模板已经存在，数据重复
                throw new CCException(CarriageExceptionEnum.NOT_ECONOMIC_ZONE_REPEAT);
            }
            //更新时判断是否已经存在该类型的模板
            long count = StreamUtil.of(list)
                    .filter(carriageEntity -> ObjectUtil.notEqual(carriageEntity.getId(), carriageDto.getId()))
                    .count();
            if (count > 0) {
                throw new CCException(CarriageExceptionEnum.NOT_ECONOMIC_ZONE_REPEAT);
            }
            //新增或更新
            return this.saveOrUpdateCarriage(carriageDto);
        }

        //3. 经济区互寄，校验关联城市是否有重复
        if (CollUtil.isEmpty(list)) {
            //直接新增或更新
            return this.saveOrUpdateCarriage(carriageDto);
        }

        //判断重复的思路：先将查询出的运费模板中的关联城市收集起来，传入的关联城市是否在此集合中
        //查询其他模板中所有的经济区列表
        List<String> associatedCityList = StreamUtil.of(list)
                //排除掉自己，检查与其他模板是否存在冲突
                .filter(carriageEntity -> ObjectUtil.notEqual(carriageEntity.getId(), carriageDto.getId()))
                //获取关联城市
                .map(CarriageEntity::getAssociatedCity)
                //将关联城市按照逗号分割
                .map(associatedCity -> StrUtil.split(associatedCity, ','))
                //将上面得到的集合展开，得到字符串
                .flatMap(StreamUtil::of)
                //收集到集合中
                .collect(Collectors.toList());

        //取交集，如果存在交集说明重复
        Collection<String> intersection = CollUtil.intersection(associatedCityList, carriageDto.getAssociatedCityList());
        if (CollUtil.isNotEmpty(intersection)) {
            throw new CCException(CarriageExceptionEnum.ECONOMIC_ZONE_CITY_REPEAT);
        }
        //不重复
        return this.saveOrUpdateCarriage(carriageDto);
    }

    private CarriageDTO saveOrUpdateCarriage(CarriageDTO carriageDto) {
        CarriageEntity carriageEntity = CarriageUtils.toEntity(carriageDto);
        boolean result = super.saveOrUpdate(carriageEntity);
        if (result) {
            return CarriageUtils.toDTO(carriageEntity);
        }
        throw new CCException(CarriageExceptionEnum.SAVE_OR_UPDATE_ERROR);
    }

    @Override
    public CarriageDTO compute(WaybillDTO waybillDTO) {
        // 1. 根据参数查找运费模板
        CarriageEntity carriage = this.carriageChainHandler.findCarriage(waybillDTO);
        if (ObjectUtil.isEmpty(carriage)) {
            throw new CCException(CarriageExceptionEnum.NOT_FOUND);
        }

        // 2. 计算计费重量（比较实际重量与体积重量，并按分段规则取整）
        double computeWeight = this.getComputeWeight(waybillDTO, carriage);

        // 3. 计算运费：首重价格 + (计费重量 - 1) * 续重价格，保留2位小数
        BigDecimal expense = BigDecimal.valueOf(carriage.getFirstWeight())
                .add(BigDecimal.valueOf(computeWeight)
                        .subtract(BigDecimal.ONE)
                        .multiply(BigDecimal.valueOf(carriage.getContinuousWeight())))
                .setScale(2, RoundingMode.HALF_UP);

        // 4. 封装结果返回
        CarriageDTO carriageDTO = CarriageUtils.toDTO(carriage);
        carriageDTO.setComputeWeight(computeWeight);
        carriageDTO.setExpense(expense.doubleValue());
        return carriageDTO;
    }

    /**
     * 计算计费重量（单位：kg）
     */
    private double getComputeWeight(WaybillDTO waybillDTO, CarriageEntity carriage) {
        // 1. 计算体积（cm^3）
        Integer volume = waybillDTO.getVolume();
        if (ObjectUtil.isEmpty(volume)) {
            if (ObjectUtil.isAllNotEmpty(waybillDTO.getMeasureLong(), waybillDTO.getMeasureWidth(), waybillDTO.getMeasureHigh())) {
                volume = waybillDTO.getMeasureLong() * waybillDTO.getMeasureWidth() * waybillDTO.getMeasureHigh();
            } else {
                volume = 0;
            }
        }

        // 2. 计算体积重量 = 体积 / 轻抛系数
        BigDecimal volumeWeight = BigDecimal.ZERO;
        if (volume > 0 && carriage.getLightThrowingCoefficient() != null && carriage.getLightThrowingCoefficient() > 0) {
            volumeWeight = BigDecimal.valueOf(volume)
                    .divide(BigDecimal.valueOf(carriage.getLightThrowingCoefficient()), 4, RoundingMode.HALF_UP);
        }

        // 3. 取实际重量与体积重量的较大值
        BigDecimal computeWeight = BigDecimal.valueOf(waybillDTO.getWeight()).max(volumeWeight);

        // 4. 按分段规则处理小数点
        // 不满1kg，按1kg计费
        if (computeWeight.compareTo(BigDecimal.ONE) < 0) {
            return 1.0d;
        }
        // 10kg以下：以0.1kg为计重单位，四舍五入保留1位小数
        if (computeWeight.compareTo(BigDecimal.TEN) < 0) {
            return computeWeight.setScale(1, RoundingMode.HALF_UP).doubleValue();
        }
        // 10-100kg：先四舍五入保留1位小数，再按0.5kg为计重单位，不足0.5kg按0.5kg算
        if (computeWeight.compareTo(BigDecimal.valueOf(100)) < 0) {
            BigDecimal rounded = computeWeight.setScale(1, RoundingMode.HALF_UP);
            BigDecimal[] divRem = rounded.divideAndRemainder(BigDecimal.ONE);
            BigDecimal integerPart = divRem[0];
            BigDecimal fractionalPart = divRem[1];
            if (fractionalPart.compareTo(BigDecimal.ZERO) == 0) {
                return integerPart.doubleValue();
            }
            if (fractionalPart.compareTo(new BigDecimal("0.5")) <= 0) {
                return integerPart.add(new BigDecimal("0.5")).doubleValue();
            }
            return integerPart.add(BigDecimal.ONE).doubleValue();
        }
        // 100kg及以上：四舍五入取整
        return computeWeight.setScale(0, RoundingMode.HALF_UP).doubleValue();
    }


    @Override
    public CarriageEntity findByTemplateType(Integer templateType) {
        if (ObjectUtil.equals(templateType, CarriageConstant.ECONOMIC_ZONE)) {
            throw new CCException(CarriageExceptionEnum.METHOD_CALL_ERROR);
        }
        LambdaQueryWrapper<CarriageEntity> queryWrapper = Wrappers.lambdaQuery(CarriageEntity.class).eq(CarriageEntity::getTemplateType, templateType).eq(CarriageEntity::getTransportType, CarriageConstant.REGULAR_FAST);
        return super.getOne(queryWrapper);
    }
}
