package com.itheima.ms.transport.mq;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.itheima.chaincloud.api.aigc.AIGCFeign;
import com.itheima.chaincloud.common.constant.Constants;
import com.itheima.chaincloud.domain.aigc.domain.OrganTypeResponse;
import com.itheima.ms.transport.entity.node.AgencyEntity;
import com.itheima.ms.transport.entity.node.BaseEntity;
import com.itheima.ms.transport.entity.node.OLTEntity;
import com.itheima.ms.transport.entity.node.TLTEntity;
import com.itheima.ms.transport.enums.OrganTypeEnum;
import com.itheima.ms.transport.mq.bean.AuthOrgContent;
import com.itheima.ms.transport.mq.bean.AuthOrgMessage;
import com.itheima.ms.transport.service.AgencyService;
import com.itheima.ms.transport.service.IService;
import com.itheima.ms.transport.service.OLTService;
import com.itheima.ms.transport.service.TLTService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 对于权限管家系统消息的处理
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthMQListener {

    private static final String TYPE_ORG = "ORG";
    private static final String OP_ADD = "ADD";
    private static final String OP_UPDATE = "UPDATE";
    private static final String OP_DEL = "DEL";

    private static final String SUFFIX_OLT = "转运中心";
    private static final String SUFFIX_TLT = "分拣中心";
    private static final String SUFFIX_AGENCY = "营业部";

    private static final double AI_MIN_CONFIDENCE = 0.8D;

    private final OLTService oltService;
    private final TLTService tltService;
    private final AgencyService agencyService;
    private final AIGCFeign aigcFeign;

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name = Constants.MQ.Queues.AUTH_TRANSPORT),
            exchange = @Exchange(name = "${rabbitmq.exchange}", type = ExchangeTypes.TOPIC),
            key = "#"
    ))
    public void listenAgencyMsg(String msg) {
        log.info("接收到消息 -> {}", msg);
        if (StrUtil.isBlank(msg)) {
            log.warn("接收到空的权限管家消息，已忽略");
            return;
        }

        AuthOrgMessage authOrgMessage;
        try {
            authOrgMessage = JSONUtil.toBean(msg, AuthOrgMessage.class);
        } catch (Exception e) {
            log.error("解析权限管家消息失败，msg={}", msg, e);
            return;
        }

        if (authOrgMessage == null || !StrUtil.equalsIgnoreCase(authOrgMessage.getType(), TYPE_ORG)) {
            return;
        }

        String operation = authOrgMessage.getOperation();
        List<AuthOrgContent> contents = authOrgMessage.getContent();
        if (StrUtil.isBlank(operation) || CollUtil.isEmpty(contents)) {
            log.warn("权限管家机构消息缺少操作类型或内容为空，operation={}", operation);
            return;
        }

        for (AuthOrgContent content : contents) {
            if (content == null || content.getId() == null) {
                log.warn("权限管家机构消息项无效，已跳过: {}", content);
                continue;
            }
            handleOrgChange(content, operation.trim().toUpperCase());
        }
    }

    private void handleOrgChange(AuthOrgContent content, String operation) {
        switch (operation) {
            case OP_ADD:
                handleAdd(content);
                break;
            case OP_UPDATE:
                handleUpdate(content);
                break;
            case OP_DEL:
                handleDelete(content);
                break;
            default:
                log.warn("未知的机构操作类型，已忽略: operation={}, bid={}, name={}",
                        operation, content.getId(), content.getName());
                break;
        }
    }

    private void handleAdd(AuthOrgContent content) {
        OrganTypeEnum organType = resolveOrganTypeByRule(content.getName());
        String targetName = content.getName();

        OrganTypeEnum existingType = findExistingOrganType(content.getId(), organType);
        if (existingType != null) {
            log.info("机构节点已存在，跳过重复新增: bid={}, name={}, existingType={}",
                    content.getId(), content.getName(), existingType);
            return;
        }

        if (organType == null) {
            OrganTypeResponse aiResponse = identifyOrganTypeByAi(content.getId(), content.getName());
            organType = parseAiOrganType(aiResponse);
            if (organType == null) {
                log.info("规则未命中且AI兜底未识别出目标三类机构，跳过新增: bid={}, name={}",
                        content.getId(), content.getName());
                return;
            }
            if (StrUtil.isNotBlank(aiResponse.getNormalizedName())) {
                targetName = aiResponse.getNormalizedName().trim();
            }
            if (Boolean.TRUE.equals(aiResponse.getSuggestReview())) {
                log.warn("AI兜底识别机构类型建议人工复核，仍正常入库: bid={}, rawName={}, normalizedName={}, type={}, confidence={}, reason={}",
                        content.getId(), content.getName(), targetName, organType,
                        aiResponse.getConfidence(), aiResponse.getReason());
            } else {
                log.info("AI兜底识别机构类型成功: bid={}, rawName={}, normalizedName={}, type={}, confidence={}, reason={}",
                        content.getId(), content.getName(), targetName, organType,
                        aiResponse.getConfidence(), aiResponse.getReason());
            }
        }

        IService<BaseEntity> service = getService(organType);
        BaseEntity entity = buildEntity(organType, content, targetName);
        service.create(entity);
        log.info("新增机构节点成功: type={}, bid={}, name={}", organType, content.getId(), targetName);
    }

    private void handleUpdate(AuthOrgContent content) {
        OrganTypeEnum preferredType = resolveOrganTypeByRule(content.getName());
        OrganTypeEnum existingType = findExistingOrganType(content.getId(), preferredType);
        if (existingType == null) {
            if (preferredType == null) {
                log.info("非目标三类机构且Neo4j中不存在该节点，跳过修改: bid={}, name={}", content.getId(), content.getName());
            } else {
                log.warn("待修改的机构节点不存在，已忽略: bid={}, name={}", content.getId(), content.getName());
            }
            return;
        }

        IService<BaseEntity> service = getService(existingType);
        BaseEntity entity = buildEntity(existingType, content, content.getName());
        service.update(entity);
        log.info("修改机构节点成功: type={}, bid={}, name={}", existingType, content.getId(), content.getName());
    }

    private void handleDelete(AuthOrgContent content) {
        OrganTypeEnum preferredType = resolveOrganTypeByRule(content.getName());
        OrganTypeEnum existingType = findExistingOrganType(content.getId(), preferredType);
        if (existingType == null) {
            if (preferredType == null) {
                log.info("非目标三类机构且Neo4j中不存在该节点，跳过删除: bid={}, name={}", content.getId(), content.getName());
            } else {
                log.warn("待删除的机构节点不存在，已忽略: bid={}, name={}", content.getId(), content.getName());
            }
            return;
        }

        IService<BaseEntity> service = getService(existingType);
        Boolean deleted = service.deleteByBid(content.getId());
        log.info("删除机构节点完成: type={}, bid={}, name={}, deleted={}",
                existingType, content.getId(), content.getName(), deleted);
    }

    private OrganTypeEnum resolveOrganTypeByRule(String name) {
        if (StrUtil.isBlank(name)) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.endsWith(SUFFIX_OLT)) {
            return OrganTypeEnum.OLT;
        }
        if (trimmed.endsWith(SUFFIX_TLT)) {
            return OrganTypeEnum.TLT;
        }
        if (trimmed.endsWith(SUFFIX_AGENCY)) {
            return OrganTypeEnum.AGENCY;
        }
        return null;
    }

    private OrganTypeResponse identifyOrganTypeByAi(Long bid, String name) {
        if (StrUtil.isBlank(name)) {
            return null;
        }
        try {
            return aigcFeign.identifyOrganType(name.trim());
        } catch (Exception e) {
            log.error("调用AI兜底识别机构类型失败，跳过处理: bid={}, name={}", bid, name, e);
            return null;
        }
    }

    private OrganTypeEnum parseAiOrganType(OrganTypeResponse response) {
        if (response == null || StrUtil.isBlank(response.getOrganType())) {
            return null;
        }
        Double confidence = response.getConfidence();
        if (confidence == null || confidence < AI_MIN_CONFIDENCE) {
            log.warn("AI返回置信度低于阈值({})，视为不可用: organType={}, confidence={}, reason={}",
                    AI_MIN_CONFIDENCE, response.getOrganType(), confidence, response.getReason());
            return null;
        }
        String type = response.getOrganType().trim().toUpperCase();
        switch (type) {
            case "OLT":
                return OrganTypeEnum.OLT;
            case "TLT":
                return OrganTypeEnum.TLT;
            case "AGENCY":
                return OrganTypeEnum.AGENCY;
            default:
                return null;
        }
    }

    private OrganTypeEnum findExistingOrganType(Long bid, OrganTypeEnum preferredType) {
        List<OrganTypeEnum> searchOrder = new ArrayList<>(3);
        if (preferredType != null) {
            searchOrder.add(preferredType);
        }
        for (OrganTypeEnum type : OrganTypeEnum.values()) {
            if (type != preferredType) {
                searchOrder.add(type);
            }
        }
        for (OrganTypeEnum type : searchOrder) {
            if (getService(type).queryByBid(bid) != null) {
                return type;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private IService<BaseEntity> getService(OrganTypeEnum organType) {
        switch (organType) {
            case OLT:
                return (IService<BaseEntity>) (IService<?>) oltService;
            case TLT:
                return (IService<BaseEntity>) (IService<?>) tltService;
            case AGENCY:
                return (IService<BaseEntity>) (IService<?>) agencyService;
            default:
                throw new IllegalArgumentException("不支持的机构类型: " + organType);
        }
    }

    private BaseEntity buildEntity(OrganTypeEnum organType, AuthOrgContent content, String name) {
        switch (organType) {
            case OLT:
                return OLTEntity.builder()
                        .bid(content.getId())
                        .name(name)
                        .parentId(content.getParentId())
                        .status(content.getStatus())
                        .build();
            case TLT:
                return TLTEntity.builder()
                        .bid(content.getId())
                        .name(name)
                        .parentId(content.getParentId())
                        .status(content.getStatus())
                        .build();
            case AGENCY:
                return AgencyEntity.builder()
                        .bid(content.getId())
                        .name(name)
                        .parentId(content.getParentId())
                        .status(content.getStatus())
                        .build();
            default:
                throw new IllegalArgumentException("不支持的机构类型: " + organType);
        }
    }
}
