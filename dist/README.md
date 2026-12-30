# DarkSnow

Плагин для Purpur/Paper 26.3: предметы и рецепты в YAML, кастомные блоки,
мебель, глифы и GUI в стиле Oraxen/Nexo, генерация ресурспака,
встроенный мировой Iris-шейдерпак и скриптовый движок **DarkScript** /
Denizen-подобный YAML. Клиентский мод, отдельный плагин-мост, костры, таланты
и VRX Clans не используются.

## Сборка

- JDK 25, Maven, Purpur API 26.3 (`provided`).
- `mvn clean package -DskipTests` → `plugin/target/DarkSnow-1.2.0.jar`.

## Команды

Корневая команда одна — `/ds`:

```
/ds give <player> <item-id> [amount]
/ds open <player> <gui-id>
/ds run <script> [args...]
/ds reload
/ds pack
/ds bench [iterations]
```

Права: `darksnow.command.give`, `.open`, `.run`, `.reload`, `.pack`, `.bench`.

## Структура `plugins/DarkSnow/`

```
config.yml             основные настройки (включая shaders и license-check)
resourcepack.zip       собранный ресурспак со встроенными шейдерами
items/                 YAML-предметы и рецепты
blocks/                кастомные блоки (note_block)
furniture/             мебель (ItemDisplay + Interaction)
glyphs/                кастомные шрифты (:id:)
guis/                  меню (Bukkit-инвентари)
scripts/               DarkScript (*.ds) и Denizen YAML (*.yml)
lang/                  сообщения ru/en
pack/                  исходники ресурспака (textures, models, font, sounds, shaders)
cache/                 сгенерированные данные (global_state.yml, можно удалить)
```

Старые файлы (`campfires.yml`, `campfires/`, `talents/`, `shaders.yml`,
`pack-output/`, `shaderpack-output/`, `data/`) автоматически удаляются при
запуске; существующий `config.yml` дополняется новыми ключами.

## Документация

- [docs/features.md](docs/features.md) — что умеет плагин и текущие ограничения;
- [docs/project-map.md](docs/project-map.md) — карта модулей и потоков данных;
- [docs/syntax.md](docs/syntax.md) — DarkScript;
- [docs/denizen.md](docs/denizen.md) — Denizen YAML;
- [docs/yaml-schema.md](docs/yaml-schema.md) — YAML-схема, `config.yml`;
- [docs/shader-effects.md](docs/shader-effects.md) — встроенные шейдеры;
- [docs/hooks.md](docs/hooks.md) — хуки PlaceholderAPI, ModelEngine, MythicMobs;
- [docs/migration.md](docs/migration.md) — миграция с Oraxen/Nexo;
- [CHANGELOG.md](CHANGELOG.md) — история изменений.
