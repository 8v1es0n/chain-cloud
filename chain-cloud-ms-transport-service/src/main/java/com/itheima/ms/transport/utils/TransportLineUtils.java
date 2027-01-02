package com.itheima.ms.transport.utils;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.NumberUtil;
import cn.hutool.core.util.ObjectUtil;
import com.itheima.chaincloud.domain.transport.domain.OrganDTO;
import com.itheima.chaincloud.domain.transport.domain.TransportLineDTO;
import com.itheima.chaincloud.domain.transport.domain.TransportLineNodeDTO;
import com.itheima.ms.transport.entity.line.TransportLine;
import com.itheima.ms.transport.enums.OrganTypeEnum;
import org.neo4j.driver.internal.value.PathValue;
import org.neo4j.driver.types.Path;
import org.neo4j.driver.types.Point;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 对象转化工具类
 *
 * @author zzj
 * @version 1.0
 */
public class TransportLineUtils {

    public static TransportLine toEntity(TransportLineDTO transportLineDTO) {
        return BeanUtil.toBeanIgnoreError(transportLineDTO, TransportLine.class);
    }

    public static TransportLineDTO toDTO(TransportLine transportLine) {
        return BeanUtil.toBeanIgnoreError(transportLine, TransportLineDTO.class);
    }

    public static List<TransportLineDTO> toDTOList(List<TransportLine> transportLine) {
        if (CollUtil.isEmpty(transportLine)) {
            return List.of();
        }
        return transportLine.stream()
                .map(TransportLineUtils::toDTO)
                .collect(Collectors.toList());
    }

    public static TransportLineNodeDTO convert(PathValue pathValue) {
        if (pathValue == null) {
            return null;
        }
        return convert(pathValue.asPath());
    }

    public static TransportLineNodeDTO convert(Path path) {
        if (path == null) {
            return null;
        }
        TransportLineNodeDTO transportLineNodeDTO = new TransportLineNodeDTO();

        path.nodes().forEach(node -> {
            Map<String, Object> map = node.asMap();
            OrganDTO organDTO = BeanUtil.toBeanIgnoreError(map, OrganDTO.class);
            if (map.containsKey("bid")) {
                organDTO.setId(Convert.toLong(map.get("bid")));
            }
            for (String label : node.labels()) {
                try {
                    organDTO.setType(OrganTypeEnum.valueOf(label).getCode());
                    break;
                } catch (IllegalArgumentException ignored) {
                    // 跳过非三类机构标签
                }
            }
            Object location = map.get("location");
            if (location instanceof Point) {
                Point point = (Point) location;
                organDTO.setLongitude(point.x());
                organDTO.setLatitude(point.y());
            } else if (ObjectUtil.isNotEmpty(location)) {
                organDTO.setLatitude(BeanUtil.getProperty(location, "y"));
                organDTO.setLongitude(BeanUtil.getProperty(location, "x"));
            }
            transportLineNodeDTO.getNodeList().add(organDTO);
        });

        path.relationships().forEach(relationship -> {
            Map<String, Object> objectMap = relationship.asMap();
            double cost = Convert.toDouble(objectMap.get("cost"), 0d);
            transportLineNodeDTO.setCost(NumberUtil.add(cost, transportLineNodeDTO.getCost().doubleValue()));
        });

        transportLineNodeDTO.setCost(NumberUtil.round(transportLineNodeDTO.getCost(), 2).doubleValue());
        return transportLineNodeDTO;
    }
}
