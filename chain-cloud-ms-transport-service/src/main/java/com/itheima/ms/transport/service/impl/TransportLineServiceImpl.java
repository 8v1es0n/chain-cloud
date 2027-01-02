package com.itheima.ms.transport.service.impl;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.NumberUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.common.exception.CCException;
import com.itheima.chaincloud.common.util.PageResponse;
import com.itheima.chaincloud.domain.transport.domain.DispatchConfigurationDTO;
import com.itheima.chaincloud.domain.transport.domain.TransportLineNodeDTO;
import com.itheima.chaincloud.domain.transport.domain.TransportLineSearchDTO;
import com.itheima.chaincloud.domain.transport.enums.DispatchMethodEnum;
import com.itheima.em.sdk.EagleMapTemplate;
import com.itheima.em.sdk.enums.ProviderEnum;
import com.itheima.em.sdk.vo.Coordinate;
import com.itheima.ms.transport.entity.line.TransportLine;
import com.itheima.ms.transport.entity.node.AgencyEntity;
import com.itheima.ms.transport.entity.node.BaseEntity;
import com.itheima.ms.transport.enums.ExceptionEnum;
import com.itheima.ms.transport.enums.TransportLineEnum;
import com.itheima.ms.transport.repository.TransportLineRepository;
import com.itheima.ms.transport.service.AgencyService;
import com.itheima.ms.transport.service.CostConfigurationService;
import com.itheima.ms.transport.service.DispatchConfigurationService;
import com.itheima.ms.transport.service.OLTService;
import com.itheima.ms.transport.service.TLTService;
import com.itheima.ms.transport.service.TransportLineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 运输路线服务实现
 */
@Service
@RequiredArgsConstructor
public class TransportLineServiceImpl implements TransportLineService {

    private final TransportLineRepository transportLineRepository;
    private final DispatchConfigurationService dispatchConfigurationService;
    private final CostConfigurationService costConfigurationService;
    private final EagleMapTemplate eagleMapTemplate;
    private final OLTService oltService;
    private final TLTService tltService;
    private final AgencyService agencyService;

    @Override
    public Boolean createLine(TransportLine transportLine) {
        if (transportLine == null
                || transportLine.getStartOrganId() == null
                || transportLine.getEndOrganId() == null) {
            throw new CCException(ExceptionEnum.START_END_ORGAN_NOT_FOUND);
        }
        if (ObjectUtil.equal(transportLine.getStartOrganId(), transportLine.getEndOrganId())) {
            throw new CCException(ExceptionEnum.TRANSPORT_LINE_ORGAN_CANNOT_SAME);
        }

        TransportLineEnum lineEnum = TransportLineEnum.codeOf(transportLine.getType());
        if (lineEnum == null) {
            throw new CCException(ExceptionEnum.TRANSPORT_LINE_TYPE_ERROR);
        }

        BaseEntity firstNode;
        BaseEntity secondNode;
        switch (lineEnum) {
            case TRUNK_LINE:
                // 干线：一级转运中心 <-> 一级转运中心，起点终点无顺序
                firstNode = this.oltService.queryByBid(transportLine.getStartOrganId());
                secondNode = this.oltService.queryByBid(transportLine.getEndOrganId());
                break;
            case BRANCH_LINE:
                // 支线：起点必须是二级转运中心，终点为一级转运中心
                firstNode = this.tltService.queryByBid(transportLine.getStartOrganId());
                secondNode = this.oltService.queryByBid(transportLine.getEndOrganId());
                break;
            case CONNECT_LINE:
                // 接驳路线：起点必须是网点，终点为二级转运中心
                firstNode = this.agencyService.queryByBid(transportLine.getStartOrganId());
                secondNode = this.tltService.queryByBid(transportLine.getEndOrganId());
                break;
            default:
                // 本次实现不包括专线与临时线路
                throw new CCException(ExceptionEnum.TRANSPORT_LINE_TYPE_ERROR);
        }

        if (firstNode == null || secondNode == null) {
            throw new CCException(ExceptionEnum.ORGAN_NOT_FOUND);
        }

        // 双向校验路线是否已存在
        Long count = this.transportLineRepository.queryCount(firstNode, secondNode);
        if (count != null && count > 0) {
            throw new CCException(ExceptionEnum.TRANSPORT_LINE_ALREADY_EXISTS);
        }

        // 通过高德驾车路径规划 2.0 计算距离与耗时，结合每公里成本配置计算路线成本（往返共用）
        fillDistanceTimeAndCost(firstNode, secondNode, transportLine);

        long now = System.currentTimeMillis();
        transportLine.setCreated(now);
        transportLine.setUpdated(now);

        Long createdCount = this.transportLineRepository.create(firstNode, secondNode, transportLine);
        return createdCount != null && createdCount > 0;
    }

    private void fillDistanceTimeAndCost(BaseEntity firstNode, BaseEntity secondNode, TransportLine transportLine) {
        if (firstNode.getLocation() == null || secondNode.getLocation() == null) {
            throw new CCException("起止机构坐标缺失，无法规划路线");
        }

        // BaseEntity.location 中 x 为纬度，y 为经度；EagleMap Coordinate 构造为 (经度, 纬度)
        Coordinate origin = new Coordinate(firstNode.getLocation().getY(), firstNode.getLocation().getX());
        Coordinate destination = new Coordinate(secondNode.getLocation().getY(), secondNode.getLocation().getX());

        // 高德路径规划 2.0 默认不返回预计耗时，需指定 show_fields=cost
        Map<String, Object> param = MapUtil.<String, Object>builder()
                .put("show_fields", "cost")
                .build();

        String driving;
        try {
            driving = this.eagleMapTemplate.opsForDirection()
                    .driving(ProviderEnum.AMAP, origin, destination, param);
        } catch (Exception e) {
            throw new CCException("调用高德路径规划失败", e);
        }

        if (StrUtil.isBlank(driving)) {
            throw new CCException("调用高德路径规划返回结果为空");
        }

        JSONObject jsonObject = JSONUtil.parseObj(driving);
        // 距离，单位：米
        Double distance = Convert.toDouble(jsonObject.getByPath("route.paths[0].distance"));
        // 时间，单位：秒（前端在 web-manager 层转换为分钟展示）
        Long duration = Convert.toLong(jsonObject.getByPath("route.paths[0].cost.duration"));
        if (distance == null || distance < 0 || duration == null || duration < 0) {
            throw new CCException("高德路径规划未返回有效的距离或耗时");
        }

        Double unitCost = this.costConfigurationService.findCostByType(transportLine.getType());
        if (unitCost == null) {
            throw new CCException(ExceptionEnum.TRANSPORT_LINE_TYPE_ERROR);
        }

        // 成本 = (距离/1000) * 每公里成本，保留 2 位小数
        double cost = NumberUtil.round(
                NumberUtil.mul(NumberUtil.div(distance.doubleValue(), 1000d), unitCost.doubleValue()), 2
        ).doubleValue();
        transportLine.setDistance(distance);
        transportLine.setTime(duration);
        transportLine.setCost(cost);
    }

    @Override
    public Boolean updateLine(TransportLine transportLine) {
        if (transportLine == null || transportLine.getId() == null) {
            throw new CCException(ExceptionEnum.TRANSPORT_LINE_NOT_FOUND);
        }
        TransportLine existing = this.transportLineRepository.queryById(transportLine.getId());
        if (existing == null) {
            throw new CCException(ExceptionEnum.TRANSPORT_LINE_NOT_FOUND);
        }

        // 仅更新允许修改的字段：cost、name、distance、time、extra
        if (transportLine.getCost() != null) {
            existing.setCost(transportLine.getCost());
        }
        if (transportLine.getName() != null) {
            existing.setName(transportLine.getName());
        }
        if (transportLine.getDistance() != null) {
            existing.setDistance(transportLine.getDistance());
        }
        if (transportLine.getTime() != null) {
            existing.setTime(transportLine.getTime());
        }
        if (transportLine.getExtra() != null) {
            existing.setExtra(transportLine.getExtra());
        }
        existing.setUpdated(System.currentTimeMillis());

        Long updatedCount = this.transportLineRepository.update(existing);
        return updatedCount != null && updatedCount > 0;
    }

    @Override
    public Boolean deleteLine(Long id) {
        if (id == null) {
            return false;
        }
        Long removedCount = this.transportLineRepository.remove(id);
        return removedCount != null && removedCount > 0;
    }

    @Override
    public PageResponse<TransportLine> queryPageList(TransportLineSearchDTO transportLineSearchDTO) {
        return this.transportLineRepository.queryPageList(transportLineSearchDTO);
    }

    @Override
    public TransportLineNodeDTO queryShortestPath(Long startId, Long endId) {
        AgencyEntity start = AgencyEntity.builder().bid(startId).build();
        AgencyEntity end = AgencyEntity.builder().bid(endId).build();
        return this.transportLineRepository.findShortestPath(start, end);
    }

    @Override
    public TransportLineNodeDTO findLowestPath(Long startId, Long endId) {
        AgencyEntity start = AgencyEntity.builder().bid(startId).build();
        AgencyEntity end = AgencyEntity.builder().bid(endId).build();
        return this.transportLineRepository.findLowestPath(start, end);
    }

    @Override
    public TransportLineNodeDTO queryPathByDispatchMethod(Long startId, Long endId) {
        DispatchConfigurationDTO configuration = this.dispatchConfigurationService.findConfiguration();
        Integer method = configuration != null
                ? configuration.getDispatchMethod()
                : DispatchMethodEnum.LOWEST_PATH.getCode();
        if (ObjectUtil.equal(DispatchMethodEnum.SHORTEST_PATH.getCode(), method)) {
            return this.queryShortestPath(startId, endId);
        }
        return this.findLowestPath(startId, endId);
    }

    @Override
    public List<TransportLine> queryByIds(Long... ids) {
        return this.transportLineRepository.queryByIds(ids);
    }

    @Override
    public TransportLine queryById(Long id) {
        return this.transportLineRepository.queryById(id);
    }
}
