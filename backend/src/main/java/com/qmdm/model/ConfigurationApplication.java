package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "configuration_applications")
@Data
@NoArgsConstructor
public class ConfigurationApplication {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "configuration_id")
    private Configuration configuration;

    @ManyToOne
    @JoinColumn(name = "application_id")
    private Application application;

    @ManyToOne
    @JoinColumn(name = "application_version_id")
    private ApplicationVersion applicationVersion;

    private Boolean remove;
    private Boolean showIcon;
    private Integer sortOrder;
    private Integer keycode;
    private Boolean bottom;
    private Boolean longtap;

    /**
     * Запускать приложение сразу после установки.
     * {@code null} — «не задано»: устройству уходит значение каталога
     * ({@link Application#getRunAfterInstall()}), то есть поведение прежних конфигураций не меняется.
     */
    @Column(name = "run_after_install")
    private Boolean runAfterInstall;

    /**
     * Запускать приложение после загрузки устройства.
     * {@code null} — «не задано»: устройству уходит значение каталога
     * ({@link Application#getRunAtBoot()}).
     */
    @Column(name = "run_at_boot")
    private Boolean runAtBoot;

    /**
     * Своё название ярлыка на устройстве (подпись под иконкой).
     * {@code null} или пустая строка — системное название приложения.
     * Значение каталога НЕ подставляется (иначе у развёрнутых устройств молча изменился бы вид ярлыков).
     */
    @Column(name = "icon_text", length = 255)
    private String iconText;

    /**
     * Своя картинка ярлыка (http/https URL; клиент грузит её Glide'ом).
     * {@code null} — системная иконка приложения.
     */
    @Column(name = "icon_url", length = 1024)
    private String iconUrl;

    /**
     * Скрыть приложение на устройстве под Device Owner
     * ({@code DevicePolicyManager.setApplicationHidden}).
     *
     * <p>{@code null}/false — не скрывать. Единственный способ убрать из киоска системные
     * приложения (удалить их нельзя). Применяется клиентом обратимо: при снятии отметки
     * приложение возвращается. Критичные пакеты (свой пакет, HOME-лаунчер, клавиатура,
     * SystemUI, GSF, установщик, Настройки) скрыть нельзя — список ведёт клиентский
     * {@code util/AppHidePolicy}.
     */
    @Column(name = "hidden")
    private Boolean hidden;
}
