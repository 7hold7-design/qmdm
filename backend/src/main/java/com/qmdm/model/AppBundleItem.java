package com.qmdm.model;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Элемент пакета приложений — приложение каталога с настройками, аналогичными
 * {@link ConfigurationApplication} (версия, ярлык, скрытие). Настройки переносятся в
 * строку конфигурации при применении пакета.
 */
@Entity
@Table(name = "app_bundle_items")
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class AppBundleItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bundle_id", nullable = false)
    private AppBundle bundle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    /** Версия: {@code null} — «авто (последняя под arch)». */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "version_id")
    private ApplicationVersion version;

    @Column(name = "remove", nullable = false)
    private Boolean remove = false;

    @Column(name = "show_icon", nullable = false)
    private Boolean showIcon = true;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "keycode", nullable = false)
    private Integer keycode = 0;

    @Column(name = "bottom", nullable = false)
    private Boolean bottom = false;

    @Column(name = "longtap", nullable = false)
    private Boolean longtap = false;

    @Column(name = "hidden", nullable = false)
    private Boolean hidden = false;

    /** Своё название ярлыка (пусто — системное название приложения). */
    @Column(name = "icon_text", length = 255)
    private String iconText;

    /** Своя картинка ярлыка (http/https URL). */
    @Column(name = "icon_url", length = 1024)
    private String iconUrl;
}
