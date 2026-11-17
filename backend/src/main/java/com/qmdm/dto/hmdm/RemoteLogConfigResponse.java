package com.qmdm.dto.hmdm;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class RemoteLogConfigResponse {
    private String status = "OK";
    private String message = null;                                // плагин ждёт это поле
    private List<RemoteLogRule> data = new ArrayList<>();         // ← было rules
}
