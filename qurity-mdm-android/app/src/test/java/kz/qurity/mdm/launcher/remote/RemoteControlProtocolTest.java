/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты разбора сообщений управления (G10).
 *
 * <p><b>Почему это «граница безопасности», а не просто парсер.</b> Сообщения приходят
 * по сети и ими <b>управляют устройством</b>: тап, свайп, ввод текста. Ошибка разбора
 * здесь — это либо выполненный «мусорный» жест в неожиданном месте экрана, либо пропущенная
 * команда. Поэтому проверяются не только «правильные» сообщения, но прежде всего
 * <b>отказы</b>: битый JSON, координаты вне диапазона, отсутствующие поля.
 */
public class RemoteControlProtocolTest {

    // ================= Тап/свайп: координаты =================

    @Test
    public void parsesDownWithValidCoordinates() {
        RemoteControlProtocol.Command cmd =
                RemoteControlProtocol.parse("{\"t\":\"down\",\"x\":0.5,\"y\":0.75}");
        assertNotNull(cmd);
        assertEquals(RemoteControlProtocol.TYPE_DOWN, cmd.getType());
        assertEquals(0.5f, cmd.getX(), 0.001f);
        assertEquals(0.75f, cmd.getY(), 0.001f);
        assertTrue(cmd.hasCoordinates());
    }

    @Test
    public void parsesUpAsNoOpGesture() {
        // `up` — завершение касания, а не отдельный жест: на устройстве он ничего не делает
        // (иначе обычное нажатие выполнялось бы дважды).
        RemoteControlProtocol.Command cmd =
                RemoteControlProtocol.parse("{\"t\":\"up\",\"x\":0.1,\"y\":0.2}");
        assertNotNull(cmd);
        assertEquals(RemoteControlProtocol.TYPE_UP, cmd.getType());
    }

    @Test
    public void parsesDragWithSourceAndTarget() {
        // Протаскивание обязано нести ОБЕ точки: откуда и куда.
        RemoteControlProtocol.Command cmd = RemoteControlProtocol.parse(
                "{\"t\":\"move\",\"x\":0.1,\"y\":0.2,\"toX\":0.8,\"toY\":0.9,\"d\":400}");
        assertNotNull(cmd);
        assertEquals(RemoteControlProtocol.TYPE_MOVE, cmd.getType());
        assertEquals(0.1f, cmd.getX(), 0.001f);
        assertEquals(0.2f, cmd.getY(), 0.001f);
        assertEquals(0.8f, cmd.getToX(), 0.001f);
        assertEquals(0.9f, cmd.getToY(), 0.001f);
        assertEquals(400L, cmd.getDragMs());
    }

    @Test
    public void dragWithoutTargetIsRejectedInsteadOfBecomingTap() {
        // Ключевая защита: сообщение с одной точкой НЕ должно превращаться в тап наугад —
        // он нажал бы случайную кнопку на устройстве (включая необратимую).
        assertNull(RemoteControlProtocol.parse("{\"t\":\"move\",\"x\":0.5,\"y\":0.5}"));
        assertNull(RemoteControlProtocol.parse("{\"t\":\"move\",\"x\":0.5,\"y\":0.5,\"toX\":0.9}"));
    }

    @Test
    public void dragDurationIsClampedToSafeRange() {
        // Длительность приходит из сети: без зажима панель могла бы занять устройство
        // одним жестом «на полчаса».
        assertEquals(RemoteControlProtocol.DEFAULT_DRAG_MS,
                RemoteControlProtocol.sanitizeDragMs(0L));
        assertEquals(RemoteControlProtocol.DEFAULT_DRAG_MS,
                RemoteControlProtocol.sanitizeDragMs(-5L));
        assertEquals(50L, RemoteControlProtocol.sanitizeDragMs(1L));
        assertEquals(5000L, RemoteControlProtocol.sanitizeDragMs(600_000L));
    }

    @Test
    public void buildsMessagesThatParseBack() {
        // Сборка и разбор рядом: иначе формат разъедется, и ошибка проявится как
        // «жест не туда» уже на живом устройстве.
        RemoteControlProtocol.Command tap =
                RemoteControlProtocol.parse(RemoteControlProtocol.tapMessage(0.25f, 0.75f));
        assertNotNull(tap);
        assertEquals(RemoteControlProtocol.TYPE_DOWN, tap.getType());

        RemoteControlProtocol.Command drag = RemoteControlProtocol.parse(
                RemoteControlProtocol.dragMessage(0.1f, 0.1f, 0.9f, 0.9f, 250L));
        assertNotNull(drag);
        assertEquals(0.9f, drag.getToX(), 0.001f);
        assertEquals(250L, drag.getDragMs());

        RemoteControlProtocol.Command key =
                RemoteControlProtocol.parse(RemoteControlProtocol.keyMessage("back"));
        assertNotNull(key);
        assertEquals("back", key.getValue());

        RemoteControlProtocol.Command text =
                RemoteControlProtocol.parse(RemoteControlProtocol.textMessage("hi"));
        assertNotNull(text);
        assertEquals("hi", text.getValue());

        // Координаты вне диапазона не должны собираться вовсе.
        assertNull(RemoteControlProtocol.tapMessage(2f, 0.5f));
    }

    @Test
    public void rejectsCoordinatesOutsideUnitRange() {
        // Значение вне 0..1 означает «мимо» или подделку — жест выполнять нельзя.
        assertNull(RemoteControlProtocol.parse("{\"t\":\"down\",\"x\":1.5,\"y\":0.5}"));
        assertNull(RemoteControlProtocol.parse("{\"t\":\"down\",\"x\":0.5,\"y\":-0.1}"));
    }

    @Test
    public void rejectsGestureWithoutCoordinates() {
        // «Теперь нажми куда-нибудь» — недопустимая команда: жест попал бы наугад.
        assertNull(RemoteControlProtocol.parse("{\"t\":\"down\"}"));
        assertNull(RemoteControlProtocol.parse("{\"t\":\"move\"}"));
    }

    // ================= Клавиши =================

    @Test
    public void parsesKeyAction() {
        RemoteControlProtocol.Command cmd =
                RemoteControlProtocol.parse("{\"t\":\"key\",\"action\":\"back\"}");
        assertNotNull(cmd);
        assertEquals(RemoteControlProtocol.TYPE_KEY, cmd.getType());
        assertEquals("back", cmd.getValue());
        assertFalse(cmd.hasCoordinates());
    }

    @Test
    public void rejectsKeyWithoutAction() {
        assertNull(RemoteControlProtocol.parse("{\"t\":\"key\"}"));
        assertNull(RemoteControlProtocol.parse("{\"t\":\"key\",\"action\":\"\"}"));
    }

    // ================= Текст =================

    @Test
    public void parsesTextValue() {
        RemoteControlProtocol.Command cmd =
                RemoteControlProtocol.parse("{\"t\":\"text\",\"v\":\"abc\"}");
        assertNotNull(cmd);
        assertEquals(RemoteControlProtocol.TYPE_TEXT, cmd.getType());
        assertEquals("abc", cmd.getValue());
    }

    @Test
    public void textWithoutValueBecomesEmptyString() {
        // Пустое поле допустимо (очистка поля), но не должно приводить к null-значению.
        RemoteControlProtocol.Command cmd = RemoteControlProtocol.parse("{\"t\":\"text\"}");
        assertNotNull(cmd);
        assertEquals("", cmd.getValue());
    }

    // ================= Служебные и мусор =================

    @Test
    public void parsesPing() {
        RemoteControlProtocol.Command cmd = RemoteControlProtocol.parse("{\"t\":\"ping\"}");
        assertNotNull(cmd);
        assertEquals(RemoteControlProtocol.TYPE_PING, cmd.getType());
    }

    @Test
    public void unknownTypeIsIgnoredNotExecuted() {
        // Сервер может оказаться новее — это не ошибка, но и не команда к исполнению.
        assertNull(RemoteControlProtocol.parse("{\"t\":\"teleport\",\"x\":0.5,\"y\":0.5}"));
    }

    @Test
    public void rejectsBrokenJsonAndEmptyInput() {
        assertNull(RemoteControlProtocol.parse(null));
        assertNull(RemoteControlProtocol.parse(""));
        assertNull(RemoteControlProtocol.parse("   "));
        assertNull(RemoteControlProtocol.parse("not a json"));
        assertNull(RemoteControlProtocol.parse("{"));
        assertNull(RemoteControlProtocol.parse("[1,2,3]"));
        assertNull(RemoteControlProtocol.parse("{\"x\":0.5}"));
    }

    @Test
    public void frameSentMessageIsValidJson() {
        String message = RemoteControlProtocol.frameSentMessage(12L, 854, 480);
        assertNotNull(message);
        assertTrue(message.contains("\"t\":\"frame\""));
        assertTrue(message.contains("\"seq\":12"));
    }
}
