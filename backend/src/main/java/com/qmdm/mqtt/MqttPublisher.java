package com.qmdm.mqtt;

import com.qmdm.model.Command;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class MqttPublisher {
    
    private final MessageChannel mqttOutboundChannel;
    private final ObjectMapper objectMapper;
    private final MqttHealthService healthService;
    
    public void publishCommand(String deviceId, Command command) {
        try {
            String topic = "qmdm/commands/" + deviceId;
            String payload = objectMapper.writeValueAsString(command);
            
            Message<String> message = MessageBuilder.withPayload(payload)
                .setHeader(MqttHeaders.TOPIC, topic)
                .setHeader(MqttHeaders.QOS, 1)
                .build();
            
            mqttOutboundChannel.send(message);
            healthService.recordSuccess();
            log.info("Command published to device {}: {}", deviceId, command.getType());
        } catch (Exception e) {
            healthService.recordFailure(e);
            log.error("Failed to publish command to device {}: {}",
                    deviceId, MqttHealthService.rootCause(e));
        }
    }
    
    public void publishDeviceStatus(String deviceId, Object status) {
        try {
            String topic = "qmdm/status/" + deviceId;
            String payload = objectMapper.writeValueAsString(status);
            
            Message<String> message = MessageBuilder.withPayload(payload)
                .setHeader(MqttHeaders.TOPIC, topic)
                .setHeader(MqttHeaders.QOS, 1)
                .setHeader(MqttHeaders.RETAINED, true)
                .build();
            
            mqttOutboundChannel.send(message);
            healthService.recordSuccess();
            log.debug("Device status published for: {}", deviceId);
        } catch (Exception e) {
            healthService.recordFailure(e);
            log.error("Failed to publish device status: {}", MqttHealthService.rootCause(e));
        }
    }
public boolean publishPushMessage(String deviceId, com.qmdm.dto.hmdm.PushMessage push) {
    try {
        // Клиент подписан на topic = deviceId (см. PushNotificationMqttWrapper.subscribe)
        String topic = deviceId;
        String payload = buildMqttJson(push);

        Message<String> message = MessageBuilder.withPayload(payload)
            .setHeader(MqttHeaders.TOPIC, topic)
            .setHeader(MqttHeaders.QOS, 1)
            .build();

        mqttOutboundChannel.send(message);
        healthService.recordSuccess();
        log.info("Push published to device {}: {}", deviceId, push.getMessageType());
        return true;
    } catch (Exception e) {
        // В лог — КОРЕНЬ причины (напр. «not authorised»), а не обёртка
        // MessageHandlingException: иначе для разбора инцидента нужен ещё и лог брокера
        // (именно так «команды не доставляются» выглядели необъяснимо, 2026-12-03).
        healthService.recordFailure(e);
        log.error("Failed to publish push to {}: {}", deviceId, MqttHealthService.rootCause(e), e);
        return false;
    }
}

private String buildMqttJson(com.qmdm.dto.hmdm.PushMessage push) {
    // Для MQTT payload должен быть JSON-объектом (не строкой),
    // потому что клиент делает obj.optJSONObject("payload")
    try {
        com.fasterxml.jackson.databind.node.ObjectNode json =
                objectMapper.createObjectNode();
        json.put("messageType", push.getMessageType());
        if (push.getPayload() != null && !push.getPayload().isEmpty()) {
            json.set("payload", objectMapper.readTree(push.getPayload()));
        } else {
            json.putNull("payload");
        }
        return objectMapper.writeValueAsString(json);
    } catch (Exception e) {
        log.warn("Failed to build MQTT json for {}", push.getMessageType(), e);
        return "{\"messageType\":\"" + push.getMessageType() + "\",\"payload\":null}";
    }
}
}
