package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

@Entity
@Table(name = "device_detailed_info")
@Data
@NoArgsConstructor
public class DeviceDetailedInfo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(name = "ts", nullable = false)
    private OffsetDateTime ts;

    // ===== Device =====
    @Column(name = "battery_level")      private Integer batteryLevel;
    @Column(name = "battery_charging")   private String  batteryCharging;
    @Column(name = "wifi_enabled")       private Boolean wifiEnabled;
    @Column(name = "gps_enabled")        private Boolean gpsEnabled;
    @Column(name = "ip")                 private String  ip;
    @Column(name = "keyguard")           private Boolean keyguard;
    @Column(name = "ring_volume")        private Integer ringVolume;
    @Column(name = "mobile_data")        private Boolean mobileData;
    @Column(name = "bluetooth")          private Boolean bluetooth;
    @Column(name = "usb_storage")        private Boolean usbStorage;
    @Column(name = "memory_total")       private Integer memoryTotal;
    @Column(name = "memory_available")   private Integer memoryAvailable;

    // ===== Wifi =====
    @Column(name = "wifi_rssi")          private Integer wifiRssi;
    @Column(name = "wifi_ssid")          private String  wifiSsid;
    @Column(name = "wifi_security")      private String  wifiSecurity;
    @Column(name = "wifi_state")         private String  wifiState;
    @Column(name = "wifi_ip")            private String  wifiIp;
    @Column(name = "wifi_tx")            private Long    wifiTx;
    @Column(name = "wifi_rx")            private Long    wifiRx;

    // ===== GPS =====
    @Column(name = "gps_state")          private String  gpsState;
    @Column(name = "gps_provider")       private String  gpsProvider;
    @Column(name = "gps_lat")            private Double  gpsLat;
    @Column(name = "gps_lon")            private Double  gpsLon;
    @Column(name = "gps_alt")            private Double  gpsAlt;
    @Column(name = "gps_speed")          private Double  gpsSpeed;
    @Column(name = "gps_course")         private Double  gpsCourse;

    // ===== Mobile 1 =====
    @Column(name = "mobile_rssi")        private Integer mobileRssi;
    @Column(name = "mobile_carrier")     private String  mobileCarrier;
    @Column(name = "mobile_number")      private String  mobileNumber;
    @Column(name = "mobile_imsi")        private String  mobileImsi;
    @Column(name = "mobile_data_flag")   private Boolean mobileDataFlag;
    @Column(name = "mobile_ip")          private String  mobileIp;
    @Column(name = "mobile_state")       private String  mobileState;
    @Column(name = "mobile_sim_state")   private String  mobileSimState;
    @Column(name = "mobile_tx")          private Long    mobileTx;
    @Column(name = "mobile_rx")          private Long    mobileRx;

    // ===== Mobile 2 =====
    @Column(name = "mobile2_rssi")       private Integer mobile2Rssi;
    @Column(name = "mobile2_carrier")    private String  mobile2Carrier;
    @Column(name = "mobile2_number")     private String  mobile2Number;
    @Column(name = "mobile2_imsi")       private String  mobile2Imsi;
    @Column(name = "mobile2_data_flag")  private Boolean mobile2DataFlag;
    @Column(name = "mobile2_ip")         private String  mobile2Ip;
    @Column(name = "mobile2_state")      private String  mobile2State;
    @Column(name = "mobile2_sim_state")  private String  mobile2SimState;
    @Column(name = "mobile2_tx")         private Long    mobile2Tx;
    @Column(name = "mobile2_rx")         private Long    mobile2Rx;

    // ===== Backup =====
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload", columnDefinition = "jsonb")
    private String rawPayload;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
