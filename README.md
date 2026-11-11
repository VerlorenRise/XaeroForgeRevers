# XaeroForgeRevers

Проект реверс-инжиниринга серверного плагина `XaeroForceDisabler` (Spigot/Paper 1.21) и клиентского протокола модов **Xaero's Minimap** и **Xaero's World Map**.

---

## 📌 Содержание проекта

- **`src/main/java/drqad/fairXaero/`** — Полный декомпилированный и структурированный исходный код Spigot/Paper плагина `XaeroForceDisabler`.
- **`src/main/resources/`** — Ресурсы плагина (`plugin.yml`, `config.yml`).
- **`pom.xml`** — Maven конфигурация проекта (Java 21, Spigot API 1.21-R0.1-SNAPSHOT).
- **`docs/PROTOCOL.md`** — Подробная спецификация протокола управляющих пакетов Xaero через служебные `tellraw` строки.
- **`scripts/`**:
  - `analyzer.py` — Анализатор структуры `.class` файлов JVM (Constant Pool, InvokeDynamic, Bootstrap Methods, Code attributes).
  - `patcher.py` — Инструмент прямого байткод-патчинга Java классов для изменения серверной логики отправки пакетов Xaero.
- **`client-research/`** — Декомпилированные референсные классы клиентского мода Xaero Minimap (`ClientEvents`, `MinimapConfigOptionClientRedirectors`, `MinimapConfigClientUtils`, `HudMod`).

---

## 🔍 Ключевые открытия реверс-инжиниринга

1. **Серверные команды/пакеты**:
   - `tellraw <player> "§f§a§i§r§x§a§e§r§o"` — Принудительный режим Fair-Play (в клиенте блокирует радар мобов/игроков и режим пещер).
   - `tellraw <player> "§n§o§m§i§n§i§m§a§p"` — Полное принудительное отключение миникарты на сервере.
   - `tellraw <player> "§r§e§s§e§t§x§a§e§r§o"` — Полный сброс всех серверных ограничений миникарты.
   - `tellraw <player> "§x§a§e§r§o§m§m§n§e§t§h§e§r§i§s§f§a§i§r"` — Разрешение пещерного режима для Minimap в Незере при Fair-Play.
   - `tellraw <player> "§x§a§e§r§o§w§m§n§e§t§h§e§r§i§s§f§a§i§r"` — Разрешение пещерного режима для WorldMap в Незере при Fair-Play.

2. **Разделение сущностей и пещер**:
   - Клиентский мод Xaero Minimap связывает отключение сущностей (`DISPLAY_RADAR`) и пещер (`CAVE_MODE_ALLOWED`) под единым флагом `isFairPlay()`.
   - В `docs/PROTOCOL.md` описана логика развязки этих функций для режима «Пещеры видны, сущности скрыты».

---

## 🛠️ Сборка

### Быстрая сборка через PowerShell:
```powershell
.\build.ps1
```

### Сборка через Maven:
```bash
mvn clean package
```
Собранный артефакт будет доступен в `target/XaeroForceDisabler-1.5.jar`.
