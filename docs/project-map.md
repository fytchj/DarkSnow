# Карта проекта DarkSnow

## Модули Maven

- `api` — публичный `io.fytchj.darksnow.api.DarkSnowApi` (версия плагина). Регистрируется в
  `ServicesManager`; другого публичного API клиентского моста нет.
- `core` — вся серверная логика: конфиг, предметы, рецепты, ресурспак, DarkScript,
  Denizen YAML, способности, хуки, команды `/ds`, проверка лицензии.
- `plugin` — точка входа `Main`: `saveDefaultConfig()`, создание/включение
  `DarkSnowCore`, регистрация API, ресурсы `plugin.yml` и `config.yml`.
- `denizen-hook` — пустая заготовка, в сборку плагина не входит.
- `tests` — сценарии регрессии для стенда (см. `tests/README.md`).

## Жизненный цикл (`DarkSnowCore.enable`)

1. `PluginFiles.ensureLayout(plugin)` — создаёт чистую структуру
   `plugins/DarkSnow/`, дополняет существующий `config.yml` новыми ключами,
   переносит старые настройки `shaders.yml` в `shaders.*`, удаляет файлы/папки
   удалённых функций (`campfires.yml`, `campfires/`, `talents/`, `shaders.yml`,
   `pack-output/`, `shaderpack-output/`, `data/`) и сохраняет примеры.
2. Мягкие хуки: `PapiHook`, `ModelEngineHook`, `MythicMobsHook`.
3. `ScriptScheduler`, `ScriptRegistry`, `EffectScheduler`, `Builtins`, `ScriptEngine`.
4. `AbilityManager`, `BenchmarkService`, `LicenseCheckService`.
5. `loadContent(false)`: конфиг → язык → ресурспак/предметы/рецепты → глифы →
   блоки → мебель → GUI → скрипты.
6. Запуск планировщика/эффектов, регистрация `/ds`, слушателей и асинхронная
   проверка лицензии.

## Пакеты `core`

| Пакет | Назначение |
|---|---|
| `config` | `DarkConfig` (типизированный доступ к `config.yml`), `PluginFiles` (структура, миграция конфига/старых файлов) |
| `items` | `ItemLoader`, `DarkSnowItem`, `ItemRegistry`, `ItemKeys`; чтение `items/*.yml`, компоненты предмета, PDC-идентификация |
| `blocks` | `BlockLoader`, `CustomBlock`, `BlockRegistry`, `NoteBlockStates`, `BlockListener`: кастомные блоки на note_block, PDC чанка, защита и дроп |
| `furniture` | `FurnitureLoader`, `FurnitureRegistry`, `FurnitureListener`: ItemDisplay + Interaction, сидение, GUI, удаление |
| `glyphs` | `GlyphRegistry`: глифы `:id:`, рендер в `<font:darksnow:default>`, авто-символы private-use |
| `gui` | `GuiLoader`, `GuiService`, `GuiListener`, `GuiDefinition`: Bukkit-инвентари и действия слотов |
| `actions` | `ActionExecutor`: Oraxen-стиль действия `[give]`, `[open]`, `[sound]`, ... для GUI/мебели/блоков |
| `recipes` | `RecipeParser`, `RecipeService`; рецепты `shaped`, `shapeless`, `furnace`, `blasting`, `smoking`, `campfire`, `stonecutting`, `smithing` |
| `pack` | `PackBuilder` (сборка `resourcepack.zip`), `ResourcePackService` (хостинг, SHA-1, отправка), `ResourcePackListener` |
| `client` | `ShaderPackService` (встраивание/отключение мирового Iris-пака), `ShaderEffects` (полностью закомментированная старая логика экранных эффектов) |
| `license` | `LicenseCheckService`: altteam.ru → fallback google.com, статусы в лог |
| `script` | Лексер, парсер, AST, `ScriptEngine`, `ScriptScheduler`, `ScriptRegistry`, `Values` |
| `script.builtins` | `Builtins` (белый список функций), `GlobalState` (`cache/global_state.yml`), `DenizenTags` (теги и модификаторы) |
| `script.denizen` | `DenizenScriptLoader` (YAML → AST), `DenizenEventBridge` (глобальные события) |
| `abilities` | `AbilityManager`, `AbilityListener`: триггеры предметов, кулдауны, условия |
| `listener` | `ItemListener`, `ResourcePackListener` |
| `command` | `DarkCommand`: `/ds give`, `/ds run`, `/ds reload`, `/ds pack`, `/ds bench` |
| `hooks` | `PapiHook`, `ModelEngineHook`, `MythicMobsHook` (рефлексия, `softdepend`) |
| `lang` | `Lang`, сообщения `lang/ru.yml`, `lang/en.yml` |
| `bench` | `BenchmarkService` для `/ds bench` |

## Потоки данных

```
items/*.yml ──► ItemLoader ──► ItemRegistry ──► /ds give, способности, рецепты
blocks/*.yml ──► BlockLoader ──► BlockRegistry ──► BlockListener, PackBuilder
furniture/*.yml ──► FurnitureLoader ──► FurnitureRegistry ──► FurnitureListener
glyphs/*.yml ──► GlyphRegistry ──► рендер :id: в предметах/текстах
guis/*.yml ──► GuiLoader ──► GuiService ──► GuiListener / ActionExecutor
pack/ + items ──► PackBuilder ──► resourcepack.zip ──► ResourcePackService ──► игроки
scripts/**/*.ds|yml ──► ScriptRegistry ──► ScriptEngine ──► Builtins
                                       └─► DenizenEventBridge ──► события Bukkit
config.yml ──► DarkConfig ──► PackBuilder/ResourcePackService/скрипты/лицензия
```

## Удалённые подсистемы

Клиентский мост DarkSnowClient (каналы, протокол, бой/кувырок/анимации/AetherShield),
пользовательские костры с катсценой, таланты и хук VRX Clans удалены. В `core`
не осталось их классов; `ShaderEffects` сохранён только как комментарий по
требованию. Команды `/ds shader(s)`, `/ds talent`, `/ds campfire` и соответствующие
builtins отсутствуют.
