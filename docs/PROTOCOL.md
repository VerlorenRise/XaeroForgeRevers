# Протокол Xaero: native rules и legacy chat

## Проверенная конфигурация

Исследованы оригинальные локальные JAR для Fabric/Minecraft 26.2:

| Мод | Версия | SHA-256 |
|---|---|---|
| Minimap | 26.6.1 | `d2fd23ffdccaa237f649f367efded753d9fbb5f19e5b8a414a25c3889e13e74b` |
| World Map | 1.47.1 | `90edd652276d54732af49b585cdb3f5ce978324ae768a38497b9d8ac516b733a` |

В обоих JAR встроена XaeroLib 1.8.3. Выводы относятся к этим версиям; совпадение номера канала в другой версии не доказывает совместимость. Официальная страница мода описывает серверные ограничения и legacy chat: [Xaero Minimap](https://modrinth.com/mod/xaeros-minimap).

## Native ClientboundRulesPacket — решение без патча клиента

В `xaero.hud.packet.MinimapPacketRegister#register` и `xaero.map.message.WorldMapMessageRegister#register` индекс **4** зарегистрирован как `ClientboundRulesPacket`. Каналы создаются через `PacketHandlerRegistry` в `HudMod#loadCommon` и `WorldMap#loadCommon`: **xaerominimap:main** и **xaeroworldmap:main**.

`xaero.lib.common.packet.payload.PacketPayloadCodec#decode` читает однобайтовый индекс, выбирает тип из реестра и вызывает его декодер. Это не VarInt, не строка JSON и не пакет XaeroLib config sync.

| Поле NBT | Minimap | World Map | Значение для нужного режима |
|---|---|---|---|
| `cm` (TAG_Byte) | allowCaveModeOnServer | allowCaveModeOnServer | 1 |
| `ncm` (TAG_Byte) | allowNetherCaveModeOnServer | allowNetherCaveModeOnServer | 1 |
| `r` (TAG_Byte) | allowRadarOnServer | отсутствует | 0 |

Minecraft 26.2 `FriendlyByteBuf#writeNbt` вызывает `NbtIo.writeAnyTag`: корень — **неназванный TAG_Compound**, без двух байтов длины имени корня. Имена дочерних TAG_Byte используют big-endian unsigned-short длину и UTF-8 (все используемые имена — ASCII).

Полный payload Minimap (21 байт):

```text
04 0a 01 00 02 63 6d 01 01 00 03 6e 63 6d 01 01 00 01 72 00 00
```

World Map (16 байт):

```text
04 0a 01 00 02 63 6d 01 01 00 03 6e 63 6d 01 00
```

В Bukkit имя канала передаётся отдельным аргументом `Player.sendPluginMessage`, в массив оно не включается. Плагин регистрирует только исходящие каналы и отправляет payload лишь игрокам, объявившим соответствующий канал. Не требуется добавлять серверный Fabric-мод или посылать handshake. Обработчики rules не проверяют handshake: они сохраняют пакет в данных текущего клиентского мира. Отдельные handshake/config пакеты не имитируются.

### Что именно блокирует радар

`xaero.hud.minimap.radar.state.RadarStateUpdater#update` очищает обновляемые списки, затем при отсутствии полноценного серверного конфигурационного канала читает `MinimapClientWorldData#getSyncedRules`. При `allowRadarOnServer == false` метод возвращается до перечисления сущностей. Настройка Display Radar в GUI при этом может оставаться включённой: запрещается наполнение радара сущностями.

### Что разрешает пещеры

`xaero.common.settings.ModSettings#caveMapsDisabled` учитывает native-поля `allowCaveModeOnServer` и `allowNetherCaveModeOnServer`. При обоих true native-правила не запрещают пещеры. `WorldMapClientConfigUtils` отдельно учитывает синхронизированные правила World Map. Поэтому плагин отправляет правила обоим модам, если оба канала доступны.

Разрешение пещер не принуждает клиента включить личную настройку отображения и не отменяет fair-play-редакцию, эффекты или другие запреты. Полноценный серверный config channel XaeroLib имеет приоритет над legacy native rules. Плагин его не регистрирует.

## Legacy system chat

`ClientEvents#handleClientSystemChatReceivedEvent` ищет маркеры в `Component#getString`, не в декоративном цвете компонента. Используются literal-строки с символом §.

| Маркер | Действие |
|---|---|
| `§r§e§s§e§t§x§a§e§r§o` | Сброс sticky chat-флагов noMinimap, fair-play, nether exception; не сбрасывает native rules |
| `§n§o§m§i§n§i§m§a§p` | Полное отключение миникарты |
| `§f§a§i§r§x§a§e§r§o` | Fair-play: запрещает радар **и** пещеры |
| `§x§a§e§r§o§m§m§n§e§t§h§e§r§i§s§f§a§i§r` | Исключение fair-play для пещер Minimap в Незере |
| `§x§a§e§r§o§w§m§n§e§t§h§e§r§i§s§f§a§i§r` | Исключение fair-play для пещер World Map в Незере |

Исключение Незера не разрешает пещеры обычного мира. `MinimapConfigClientUtils#isFairPlayForCaveMode` и `MinimapConfigOptionClientRedirectors` связывают оба ограничения именно для legacy fair-play. Это не означает, что в native-протоколе нет раздельных флагов.

Порядок автоматического применения в плагине: reset chat-флагов → при необходимости disable или fair chat → актуальные native rules. В режиме по умолчанию fair-пакет отсутствует. Все native-флаги отправляются заново, чтобы старый запрет радара/пещер не сохранялся при переходе в другой мир. Respawn тоже пересоздаёт клиентские данные мира, поэтому требует повторной отправки.

## Воспроизводимая проверка

`src/test/compat/ClientProtocolCheck.java` создаёт настоящие реестры Minimap и World Map, декодирует payload плагина настоящим `PacketPayloadCodec`, проверяет тип результата и все флаги. Проверяются 16 сочетаний политики для каждого мода, без остаточных байтов. `scripts/verify_client_protocol.py` собирает classpath из оригинальных клиентских JAR, вложенной XaeroLib и кеша vanilla Minecraft; записывает версии/SHA-256 в JSON. Клиентские моды не патчатся и не распространяются вместе с плагином.

Этот тест проверяет формат и диспетчеризацию пакетов, но не сетевую регистрацию на реальном Purpur-сервере и не отрисовку в игре. Для последнего нужен ручной сценарий из README.
