# Xaero Minimap & WorldMap Protocol Reverse Engineering

Документация по реверс-инжинирингу протокола взаимодействия серверных плагинов и клиентских модов **Xaero's Minimap** и **Xaero's World Map**.

---

## 1. Механизм передачи серверных пакетов

Xaero Minimap и WorldMap используют скрытые служебные последовательности форматирования в системных сообщениях чата (`tellraw` / System Chat Components). Клиентский мод перехватывает входящие системные сообщения в `xaero.common.events.ClientEvents#handleClientSystemChatReceivedEvent` и ищет специфические строки с Minecraft параграфами (`\u00a7` / `§`).

### Таблица управляющих пакетов

| Пакет (строка) | Unicode последовательность | Действие в клиенте |
|---|---|---|
| `§r§e§s§e§t§x§a§e§r§o` | `\u00a7r\u00a7e\u00a7s\u00a7e\u00a7t\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o` | **Сброс ограничений**: `noMinimap = false`, `fairPlay = false`, `netherFairPlay = false`. Разрешено всё. |
| `§n§o§m§i§n§i§m§a§p` | `\u00a7n\u00a7o\u00a7m\u00a7i\u00a7n\u00a7i\u00a7m\u00a7a\u00a7p` | **Полное отключение**: `noMinimap = true`. Миникарта полностью перестаёт отображаться. |
| `§f§a§i§r§x§a§e§r§o` | `\u00a7f\u00a7a\u00a7i\u00a7r\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o` | **Режим Fair-play**: `fairPlayOnlyMessageReceived = true`. Блокирует радар сущностей и пещерный режим. |
| `§x§a§e§r§o§m§m§n§e§t§h§e§r§i§s§f§a§i§r` | `\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a7m\u00a7m\u00a7n\u00a7e\u00a7t\u00a7h\u00a7e\u00a7r\u00a7i\u00a7s\u00a7f\u00a7a\u00a7i\u00a7r` | **Исключение для Незера (Minimap)**: `consideringNetherFairPlayMessage = true`. Разрешает пещеры в Незере при Fair-play. |
| `§x§a§e§r§o§w§m§n§e§t§h§e§r§i§s§f§a§i§r` | `\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a7w\u00a7m\u00a7n\u00a7e\u00a7t\u00a7h\u00a7e\u00a7r\u00a7i\u00a7s\u00a7f\u00a7a\u00a7i\u00a7r` | **Исключение для Незера (WorldMap)**: разрешает режим пещер на глобальной карте в Незере при Fair-play. |

---

## 2. Архитектура клиентских ограничений Xaero

В клиентском коде (`xaero.hud.minimap.config.option.value.redirect.MinimapConfigOptionClientRedirectors`):

```java
// 1. Блокировка радара сущностей (Entity Radar)
manager.register(
    MinimapProfiledConfigOptions.DISPLAY_RADAR,
    () -> false,
    channel -> HudMod.INSTANCE.isFairPlay(),
    null, null, () -> FAIRPLAY_TOOLTIP
);

// 2. Блокировка пещерного режима (Cave Mode)
manager.register(
    MinimapProfiledConfigOptions.CAVE_MODE_ALLOWED,
    () -> false,
    channel -> MinimapConfigClientUtils.isFairPlayForCaveMode() || HudMod.INSTANCE.getSettings().caveMapsDisabled() || MinimapConfigClientUtils.hasNoCaveModeEffect(),
    null, null, () -> ...
);
```

### Логика `isFairPlayForCaveMode()`

В `MinimapConfigClientUtils.java`:
```java
public static boolean isFairPlayForCaveMode() {
    boolean fairplay = HudMod.INSTANCE.isFairPlay();
    if (!fairplay) {
        return false;
    }
    ClientLevel level = Minecraft.getInstance().level;
    if (level == null) {
        return true;
    }
    MinimapSession session = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
    if (session == null) {
        return true;
    }
    MinimapProcessor processor = session.getProcessor();
    return !processor.isConsideringNetherFairPlayMessage() || level.dimension() != Level.NETHER;
}
```

---

## 3. Разделение сущностей и пещер («Пещеры видно, сущности скрыты»)

По умолчанию в стандартном сервере пакет `§f§a§i§r§x§a§e§r§o` блокирует **одновременно** и радар сущностей, и пещерный режим.

Чтобы отключить **только отображение сущностей**, но оставить **пещеры включёнными**:
1. Клиент получает `§f§a§i§r§x§a§e§r§o` -> `isFairPlay()` становится `true`.
2. В `MinimapConfigClientUtils#isFairPlayForCaveMode` метод принудительно возвращает `false`:
   - В результате `DISPLAY_RADAR` принудительно выключен (`() -> false`), сущности **НЕ видны**.
   - Опция `CAVE_MODE_ALLOWED` остаётся активной (`false` не форсируется), пещеры **ВИДНЫ**.
