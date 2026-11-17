package com.qmdm.dto;

import lombok.Data;
import java.util.List;

@Data
public class BulkGroupRequest {
    private List<String> deviceIds;   // id (UUID), не deviceId
    private String groupId;           // null => отвязать
}
