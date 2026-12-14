package com.qmdm.dto.profile;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Новый порядок профилей на цели: список {@code profileId} <b>от сильнейшего к слабейшему</b>.
 *
 * <p>Полная замена набора: профили, которых нет в списке, с цели снимаются. Пустой список —
 * «на цели не остаётся ни одного профиля». Порядок строк становится полем {@code priority}
 * (0 — первая строка), поэтому в панели достаточно перетаскивания.
 */
@Data
public class ProfileAssignOrderRequest {

    @Size(max = 100, message = "Не более 100 профилей на одну цель")
    private List<String> profileIds = new ArrayList<>();
}
