# Возможности DarkSnow

DarkSnow — серверный плагин для Purpur/Paper 26.3 с собственным ресурспаком,
скриптовым движком DarkScript, предметами/рецептами в YAML и встроенным мировым
шейдерпаком. Клиентский мод и отдельный плагин-мост не требуются.

## Предметы и рецепты (`items/*.yml`)

- `material`, `display-name`, `lore`, `item-model`, `custom-model-data` (число,
  floats, strings, flags, colors), `tooltip-style`, `glint` / `enchantment-glint-override`.
- `unbreakable`, `durability`, `max-stack-size`, `enchantable`, `rarity`,
  `enchantments`, `flags`, `attributes`, `hide-tooltip`, `fire-resistant`, `glider`,
  `dye-color`, `food` (`nutrition`, `saturation`, `can-always-eat`, `use-cooldown`).
- `armor` (`slot`, `defense`, `toughness`, `knockback-resistance`, `durability`),
  `equipment` (`slot`, `model`, `damage-on-hurt`), `trim`, `skull` / `skull-owner` /
  `skull-texture`, `placeholders`, `script` и `abilities`.
- Рецепты в поле `recipes`: `shaped`, `shapeless`, `furnace`, `blasting`, `smoking`,
  `campfire`, `stonecutting`, `smithing` (регистрируются в Bukkit при загрузке).

## Способности

- Триггеры: клики/удары по предмету, атака/получение урона/убийство, смена руки,
  sneak/jump/consume, damage/break предмета, block break/place, death/respawn,
  projectile hit.
- У способности: `trigger`, `function` или `script`, `cooldown`, `cooldown-group`,
  `require-target`, `condition`, `placeholders`.
- PlaceholderAPI в имени, lore, placeholders, сообщениях и `condition`.

## Кастомные блоки (`blocks/*.yml`)

- Блоки реализованы на note_block: id хранится в PDC чанка, состояние
  note-block резервируется автоматически (до 400 блоков) и восстанавливается при
  загрузке чанка.
- Поля: `display-name`, `lore`, `item-model`, `model`, `hardness`, `drop`
  (`self` / `none` / id предмета или блока), `drop-amount`, `actions`.
- Предмет блока (`ItemKeys.BLOCK_ID`) ставится ПКМ, ломается с дропом,
  защищён от поршней, взрывов, огня и физики; действия — по ПКМ.
- Скрипты: `set_custom_block(loc, id)`, `custom_block_id(loc)`.

## Мебель (`furniture/*.yml`)

- ItemDisplay + Interaction: ставится ПКМ по блоку, убирается Shift+ПКМ или удар
  (в креативе без дропа), защищена от урона.
- Поля: `material`, `display-name`, `lore`, `item-model`, `hitbox` (`width`,
  `height`), `sit` + `seat-height` (невидимое кресло), `transform`, `actions`,
  `gui` (открывает GUI по ПКМ).
- Иконки: `pack/textures/furniture/<id>.png` (или `item/<id>.png`).

## Глифы и шрифты (`glyphs/*.yml`)

- Токен `:id:` в любом тексте плагина (названия, lore, GUI, actionbar, title,
  сообщения, языки) превращается в символ кастомного шрифта.
- Поля: `texture` (по умолчанию `font/<id>.png`), `ascent`, `height`,
  опционально `char` (по умолчанию авто из private-use area).
- Скрипт: `glyph('id')`; графики: `pack/textures/font/<имя>.png`.

## GUI (`guis/*.yml`)

- Открытие: `/ds open <player> <gui>`, `open_gui(player, 'id')`, из мебели/блока
  через поле `gui`, из слота действие `[open]`.
- Поля: `title` (MiniMessage), `rows` (1..6), `fill` (заполнитель), `slots`
  (`N`, `N-M` → `item`, `material`, `display-name`, `lore`, `glint`, `amount`).
- Действия слотов (Oraxen-стиль): `[give]`, `[message]`, `[actionbar]`,
  `[title]`, `[open]`, `[close]`, `[sound]`, `[console]`, `[player]`;
  `%player%` и PlaceholderAPI подставляются.

## Скриптовый движок DarkScript

- `.ds`-скрипты и Denizen-подобные YAML (`scripts/**/*.yml`) компилируются в общий AST.
- Переменные и выражения, `if`/`elif`/`else`, `for`, `while`, `repeat`, `chance`,
  `break`/`continue`, функции с `return`, события, `wait` без отдельного таска на вызов.
- Белый список builtins: сущности, блоки, инвентарь, здоровье, эффекты, партиклы
  (`ring`, `wave`, `beam`, `helix`, `sphere`), состояние (PDC/глобальное), математика,
  строки, списки, мир, PlaceholderAPI, ModelEngine и MythicMobs.
- Песочница без рефлексии, файлового I/O и сети; лимит шагов и таймаут.
- Denizen YAML: команды/теги/события из [denizen.md](denizen.md), включая
  `random`, `foreach ... index:`, флаги `:+N`/`:-N`/`remove` и расширенные
  теги сервера/мира/локации.
- Оптимизация: скомпилированный AST с кэшем по mtime/размеру, индекс глобальных
  событий, кэш путей тегов, однотиковый планировщик `wait`. `/ds bench` показывает
  parse/ability/stress-метрики.

## Ресурспак и шейдеры

- Сборка `resourcepack.zip` из `pack/` и определений предметов: модели предметов,
  equipment-модели, копирование пользовательских `assets/`, `font/`, `sounds/`.
- Хостинг `none` / `self-host` / `external`, отправка при входе с задержкой,
  prompt и force.
- Мировой Iris-шейдерпак на основе MIT-шаблона Glimmer встраивается в `resourcepack.zip`
  при `shaders.enabled: true`. Настройки — в `config.yml` (`shaders.*`), при
  `shaders.enabled: false` файлы шейдеров в пак не попадают.

## Хуки и сервисы

- Мягкие хуки: PlaceholderAPI, ModelEngine R4.x, MythicMobs 5.x
  (`softdepend` + рефлексия), см. [hooks.md](hooks.md).
- `LicenseCheckService`: асинхронная проверка доступности `altteam.ru` с fallback на
  `google.com`, результат пишется в лог; на геймплей не влияет.
- Публичный API `DarkSnowApi` (версия плагина) через `ServicesManager`.

## Структура и миграция

`plugins/DarkSnow/`: `config.yml`, `resourcepack.zip`, `items/`, `blocks/`,
`furniture/`, `glyphs/`, `guis/`, `scripts/`, `lang/`, `pack/`, `cache/`.
Старые файлы удалённых функций (`campfires.yml`, `campfires/`,
`talents/`, `shaders.yml`, `pack-output/`, `shaderpack-output/`, `data/`)
автоматически убираются при запуске; `config.yml` дополняется новыми ключами.

## Удалено в текущей версии

- Клиентский мост DarkSnowClient и каналы модов (логика экранных шейдеров
  оставлена комментарием в `ShaderEffects.java`).
- Пользовательские костры/катсцена, система талантов, интеграция VRX Clans.
- Отдельный `shaders.yml` и команды `/ds shader(s)`, `/ds talent`, `/ds campfire`.

## Ограничения

- Denizen YAML не покрывает все возможности Denizen: нет world/entity/NPC-скриптов,
  очередей/`queue`, полного API инвентарей и части тегов/событий.
- Кастомные блоки — только на note_block (нельзя менять форму хитбокса), мебель —
  ItemDisplay-модель без мультисоставных моделей; нет кастомных сущностей,
  эмодзи-чат-глифов с заменой символов, анимированной мебели и продвинутых
  механик Oraxen (эмиссия света, подгруппы, механики-компоненты).
