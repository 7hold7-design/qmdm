package com.qmdm.dto.log;

import lombok.Data;

@Data
public class DeviceLogFilter {
    private String deviceNumber;   // точное совпадение
    private String deviceId;       // точное совпадение
    private Integer minLevel;      // >= (например, 4 = INFO и выше)
    private Integer maxLevel;      // <=
    private String packageId;      // точное совпадение
    private Long fromTs;           // timestamp >=
    private Long toTs;             // timestamp <=
    private String search;         // LIKE %search% по message

    // Пагинация
    private int page = 0;
    private int size = 50;
    private String sort = "timestamp,desc"; // поле,направление
}
