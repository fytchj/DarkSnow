# YAML-схема DarkSnow

## Где лежат файлы

```
plugins/DarkSnow/
├── config.yml
├── resourcepack.zip          # собранный пак (шейдеры встроены при shaders.enabled: true)
├── items/*.yml
├── blocks/*.yml              # кастомные блоки (note_block)
├── furniture/*.yml           # мебель (ItemDisplay + Interaction)
├── glyphs/*.yml              # кастомные шрифты (:id:)
├── guis/*.yml                # меню (Bukkit-инвентари)
├── scripts/**/*.ds
├── scripts/**/*.yml          # Denizen YAML (см. denizen.md)
├── lang/*.yml
├── pack/
│   ├── textures/item/<id>.png
│   ├── textures/block/<id>.png
│   ├── textures/furniture/<id>.png
│   ├── textures/font/<id>.png
│   ├── textures/entity/equipment/humanoid/<id>.png
│   ├── textures/entity/equipment/humanoid_leggings/<id>.png
│   ├── models/item/<id>.json
│   ├── font/
│   ├── sounds/
│   └── shaders/               # опциональные переопределения шейдеров
└── cache/                     # сгенерированные данные, можно удалить
```

У мягких хуков (PlaceholderAPI, ModelEngine, MythicMobs) нет
YAML-настроек в DarkSnow — они подключаются автоматически при наличии плагинов,
см. [hooks.md](hooks.md).

ID предмета — ключ верхнего уровня в `items/*.yml`. Допустимы `a-z`, `0-9`, `_`, `-`.
ID должен совпадать с именем текстуры/модели, если используется авто-модель.

## Предмет

```yaml
frost_blade:
  material: DIAMOND_SWORD          # обязательное поле, Bukkit Material
  display-name: "<gradient:#7dd3fc:#3b82f6>Ледяной клинок</gradient>"
  lore:
    - "<gray>Выкован из вечной мерзлоты.</gray>"
  item-model: "darksnow:frost_blade"   # опционально; по умолчанию darksnow:<id>, если есть текстура
  custom-model-data: 1001              # опционально, для ванильных моделей
  unbreakable: false
  enchantments:
    sharpness: 5
    unbreaking: 3
  flags:
    - HIDE_ATTRIBUTES
    - HIDE_UNBREAKABLE
  attributes:
    attack_damage: 9.5
    attack_speed: -2.2
  script: frost_blade
```

| Поле | Тип | Описание |
|---|---|---|
| `material` | string | Bukkit Material, обязателен |
| `display-name` | MiniMessage | имя предмета |
| `lore` | list[MiniMessage] | описание |
| `item-model` | key | `namespace:path` модели предмета |
| `custom-model-data` | int | CustomModelData |
| `custom-model-data-floats` | list[float] | компонент CustomModelData (floats) |
| `custom-model-data-strings` | list[string] | компонент CustomModelData (strings) |
| `custom-model-data-flags` | list[bool] | компонент CustomModelData (flags) |
| `custom-model-data-colors` | list[color] | компонент CustomModelData (colors, `#RRGGBB`/имя) |
| `unbreakable` | bool | неразрушаемый |
| `durability` | int | максимальная прочность (`Damageable#setMaxDamage`) |
| `max-stack-size` | int | размер стака 1..99 |
| `rarity` | enum | `COMMON` / `UNCOMMON` / `RARE` / `EPIC` |
| `tooltip-style` | key | стиль подсказки, например `minecraft:bundle` |
| `glint` / `enchantment-glint-override` | bool | принудительное зачарование-переливание вкл/выкл |
| `hide-tooltip` | bool | скрыть всю подсказку |
| `fire-resistant` | bool | не горит в лаве/огне |
| `glider` | bool | позволяет планировать как элитры |
| `enchantable` | int | максимальный уровень зачарования |
| `dye-color` | color | цвет кожаной брони |
| `skull-owner` / `skull-texture` | string | голова игрока: ник или base64-текстура |
| `skull` | map | `owner` / `texture` (альтернатива полям выше) |
| `food` | map | `nutrition`, `saturation`, `can-always-eat`, `use-cooldown` |
| `trim` | map | `pattern` и `material` декоративной отделки брони |
| `enchantments` | map | `enchantment: level` |
| `flags` | list | `ItemFlag` |
| `attributes` | map | абсолютные атрибуты |
| `placeholders` | map | значения для скрипта/способностей |
| `script` | string | скрипт по умолчанию |
| `abilities` | map | способности (см. ниже) |
| `armor` | map | параметры брони |
| `equipment` | map | модель экипировки |
| `recipes` | map | рецепты предмета (см. ниже) |

### Компоненты предмета (Oraxen/Nexo-совместимые)

```yaml
mana_berry:
  material: SWEET_BERRIES
  display-name: "<aqua>Ягода маны</aqua>"
  rarity: RARE
  max-stack-size: 32
  glint: true
  fire-resistant: true
  food:
    nutrition: 6
    saturation: 8.0
    can-always-eat: true
    use-cooldown: 1.5

mana_crystal:
  material: PLAYER_HEAD
  skull-texture: "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvLi4uIn19fQ=="

mana_leggings:
  material: NETHERITE_LEGGINGS
  dye-color: "#22d3ee"
  trim:
    pattern: spire
    material: amethyst
  durability: 800
  tooltip-style: "minecraft:bundle"
  hide-tooltip: false
```

### Рецепты

Рецепты объявляются внутри предмета-результата. Ключ рецепта — `<id>_<recipe>`,
поэтому перезагрузка `/ds reload` снимает старые и регистрирует новые рецепты
без дубликатов. В `ingredients` / `input` можно указывать как ванильные материалы
(`stick`, `minecraft:diamond`), так и ID предметов DarkSnow (`mana_crystal` или
`darksnow:mana_crystal`).

```yaml
mana_leggings:
  material: NETHERITE_LEGGINGS
  display-name: "<aqua>Поножи маны</aqua>"
  recipes:
    craft:
      type: shaped
      shape:
        - "C C"
        - "C C"
        - "C C"
      ingredients:
        C: mana_crystal
      amount: 1
    smelt:
      type: furnace
      input: minecraft:netherite_scrap
      experience: 0.5
      cook-time: 200
    upgrade:
      type: smithing
      template: netherite_upgrade_smithing_template
      base: minecraft:netherite_leggings
      addition: mana_crystal
```

Поддерживаемые `type`: `shaped`, `shapeless`, `furnace`, `blasting`, `smoking`,
`campfire`, `stonecutting`, `smithing`. Для `shapeless` используйте список
`ingredients`; для `smithing` — `template`, `base`, `addition`; необязательные
поля — `amount`, `experience`, `cook-time`, `group`.

## Кастомные блоки (`blocks/*.yml`)

Блок на note_block: состояние резервируется автоматически, id живёт в PDC чанка
и переживает перезагрузки и смену состояний. Текстура —
`pack/textures/block/<id>.png`; модель по умолчанию `darksnow:block/<id>`.

```yaml
frost_ore:
  display-name: "<aqua>Морозная руда</aqua>"
  lore:
    - "<gray>Покрыта вечной мерзлотой.</gray>"
  hardness: 1.5
  drop: self            # self | none | id предмета/блока/мебели
  drop-amount: 1
  # item-model: "darksnow:frost_ore"
  # model: "darksnow:block/frost_ore"
  actions:
    - "[sound] block.stone.place 0.8 1.2"
```

| Поле | Тип | Описание |
|---|---|---|
| `display-name` | MiniMessage | имя предмета блока |
| `lore` | list[MiniMessage] | описание |
| `item-model` | key | модель предмета (по умолчанию `darksnow:<id>`) |
| `model` | key | модель блока в `assets/<ns>/models/` |
| `hardness` | float | декоративное поле для своих расчётов |
| `drop` | string | `self`, `none` или id предмета/блока |
| `drop-amount` | int | количество дропа (1..64) |
| `actions` | list | действия по ПКМ (см. «Действия GUI/мебели») |

Предмет блока (`/ds give <player> <id>`) ставится как обычный блок; при ломании
дроп задаётся `drop`. Поршни, взрывы, огонь и физика не трогают такие блоки.

## Мебель (`furniture/*.yml`)

Мебель — пара ItemDisplay (модель) + Interaction (хитбокс/клики). Текстура —
`pack/textures/furniture/<id>.png` (или `item/<id>.png`).

```yaml
frost_chair:
  material: PAPER               # материал предмета-иконки
  display-name: "<aqua>Морозный трон</aqua>"
  lore:
    - "<dark_gray>ПКМ — сесть</dark_gray>"
  hitbox:
    width: 0.8
    height: 1.0
  sit: true
  seat-height: 0.55
  transform: fixed              # NONE, HEAD, BODY, FIXED, ...
  actions:
    - "[actionbar] <aqua>Вы сели на трон.</aqua>"

frost_table:
  material: PAPER
  display-name: "<aqua>Морозный стол</aqua>"
  gui: example_menu             # открыть GUI по ПКМ
  hitbox:
    width: 1.6
    height: 0.9
```

| Поле | Тип | Описание |
|---|---|---|
| `material` | Material | материал предмета-иконки |
| `display-name` / `lore` | MiniMessage | имя/описание предмета |
| `item-model` | key | модель предмета (по умолчанию `darksnow:<id>`) |
| `hitbox` | map | `width` (0.1..64), `height` (0.1..64) Interaction |
| `sit` | bool | невидимое кресло по ПКМ |
| `seat-height` | float | высота сиденья от основания |
| `transform` | enum | ItemDisplay transform (`fixed`, `head`, `body`, ...) |
| `gui` | string | GUI, открываемый по ПКМ |
| `actions` | list | действия по ПКМ |

Ставится ПКМ по блоку (занимает воздух), убирается Shift+ПКМ или ударом
(в креативе без дропа), урон по мебели отменяется.

## Глифы (`glyphs/*.yml`)

Кастомные символы шрифта. Токен `:id:` заменяется в текстах предметов, блоков,
мебели, GUI, языков и скриптов (`glyph('id')`) на символ с тегом
`<font:darksnow:default>`. Символ выбирается автоматически из private-use area
(E000+); можно задать вручную полем `char`.

```yaml
rarity_icon:
  texture: font/example.png    # pack/textures/font/example.png
  ascent: 8
  height: 8
  # char: "\uE000"             # необязательно, иначе авто
```

| Поле | Тип | Описание |
|---|---|---|
| `texture` | path | PNG в `pack/textures/` (по умолчанию `font/<id>.png`) |
| `ascent` | int | вертикальный сдвиг (-256..512) |
| `height` | int | высота глифа в пикселях (1..512) |
| `char` | string | символ вручную (иначе авто из E000+) |

## GUI (`guis/*.yml`)

Bukkit-инвентарь с действиями слотов. Открытие: `/ds open <player> <id>`,
`open_gui(player, 'id')`, поле `gui` у мебели/блока, действие `[open] <id>`.

```yaml
example_menu:
  title: "<gradient:#a5f3fc:#3b82f6>Морозное меню</gradient>"
  rows: 3
  fill:                          # заполнитель пустых слотов
    material: LIGHT_BLUE_STAINED_GLASS_PANE
    display-name: " "
  slots:
    11:                          # один слот или диапазон "19-21"
      item: frost_blade          # предмет DarkSnow/блок/мебель
      actions:
        - "[give] frost_blade 1"
        - "[message] <aqua>Получен Ледяной клинок!</aqua>"
        - "[sound] entity.player.levelup 0.8 1.4"
    13:
      material: NOTE_BLOCK       # или явный предмет
      display-name: "<aqua>Фрост-руда</aqua>"
      lore:
        - "<gray>ПКМ — получить блок.</gray>"
      actions:
        - "[give] frost_ore 1"
    15:
      material: BARRIER
      display-name: "<red>Закрыть</red>"
      actions:
        - "[close]"
```

| Поле | Тип | Описание |
|---|---|---|
| `title` | MiniMessage | заголовок окна |
| `rows` | int | 1..6 строк |
| `fill` | map | `material`, `display-name`, `lore`, `glint`, `amount` для пустых слотов |
| `slots` | map | ключ — номер слота или диапазон `N-M` (с нуля) |
| слот `.item` | string | id предмета/блока/мебели DarkSnow |
| слот `.material` | Material | ванильный материал |
| слот `.display-name` / `.lore` | MiniMessage | текст слота |
| слот `.glint` | bool | переливание |
| слот `.amount` | int | количество в стеке |
| слот `.actions` | list | действия при клике (см. ниже) |

### Действия GUI/мебели

`[give] <id> [amount]`, `[message] <text>`, `[actionbar] <text>`,
`[title] <text>|<subtitle>`, `[open] <gui>`, `[close]`, `[sound] <name> [volume pitch]`,
`[console] <command>`, `[player] <command>` (тег можно опустить — тогда строка
считается `[message]`). `%player%` и PlaceholderAPI-плейсхолдеры подставляются,
`:glyph:` рендерится.

### Атрибуты

Простая форма:

```yaml
attributes:
  attack_damage: 9.5
  attack_speed: -2.2
```

Расширенная форма:

```yaml
attributes:
  attack_damage:
    amount: 9.5
    operation: ADD_NUMBER       # ADD_NUMBER | ADD_SCALAR | MULTIPLY_SCALAR_1
    slot: MAINHAND             # EquipmentSlotGroup
```

`attributes` задают **абсолютные** значения и заменяют ванильные модификаторы предмета.

### Броня

```yaml
frost_helmet:
  material: NETHERITE_HELMET
  armor:
    defense: 5
    toughness: 4
    knockback-resistance: 0.1
    durability: 500
  equipment:
    slot: HEAD
    model: "darksnow:frost_helmet"
    damage-on-hurt: true
```

`equipment.slot` можно не указывать — слот выводится из материала (`_HELMET`, `_CHESTPLATE`,
`_LEGGINGS`, `_BOOTS`). Для нагрудника с двумя слоями используйте
`pack/textures/entity/equipment/humanoid_leggings/`.

## Способности

```yaml
awakened_lichblade:
  script: awakened_lichblade
  abilities:
    soul_reaper:
      trigger: on_item_right_click
      function: ability_soul_reaper
      cooldown: 8s
      cooldown-group: weapons
      require-target: true
      condition: "player.food_level >= 6"
      placeholders:
        damage: 4
```

| Поле | Описание |
|---|---|
| `trigger` | событие; список ниже |
| `function` | функция в скрипте; если нет — обработчик `on <trigger>:` |
| `script` | переопределяет `script` предмета |
| `cooldown` | `8s`, `500ms`, `20t`, число = секунды |
| `cooldown-group` | общий кулдаун для группы |
| `require-target` | не запускать без цели в прицеле |
| `condition` | выражение DarkScript до кулдауна |
| `placeholders` | значения, доступные как переменные и `ability.*` |

Триггеры:

```
item_right_click, item_left_click
item_sneak_right_click, item_sneak_left_click
item_hit_entity, player_attack, player_damaged, player_kill
player_swap_hand, player_sneak_swap_hand
player_sneak, player_jump, player_consume
item_damage, item_break
block_break, block_place
player_death, player_respawn
projectile_hit
```

## `placeholders`

```yaml
placeholders:
  damage: 4
  bonus: "%some_papi_placeholder%"
```

Числа приходят как `double`, строки — как строки. Строки с `%...%` разрешаются
PlaceholderAPI для игрока при запуске способности. Значения доступны в скрипте
как обычные переменные и через `ability.damage`.

## `config.yml`

Актуальный шаблон находится в `plugin/src/main/resources/config.yml`. Основные секции:

```yaml
debug: false
language: ru

resource-pack:
  enabled: true
  generation:
    enabled: true
    output: resourcepack.zip
    format: 97
    description: "DarkSnow"
  hosting:
    mode: none             # none | self-host | external
    host: 0.0.0.0
    port: 8080
    public-url: "http://127.0.0.1:8080"
    external-url: ""
  sending:
    enabled: true
    delay-ticks: 20
    prompt: "<gold>Установите ресурспак DarkSnow, чтобы видеть кастомные предметы.</gold>"
    force: false

performance:
  script-timeout-ms: 50
  ast-cache-size: 256

shaders:
  enabled: true
  shadows: true
  clouds: true
  shadow-distance-chunks: 12
  shadow-map-resolution: 1024
  shadow-samples: 4
  saturation: 0.7
  contrast: 1.05
  exposure: 35
  godrays: 1
  tint: "#d1e6ff"
  tint-amount: 0.35
  tint-lift: "#02040a"

license-check:
  enabled: true
  primary-url: "https://altteam.ru/"
  fallback-url: "https://www.google.com/"
  timeout-ms: 3000
```

### Шейдеры

Настройки мирового Iris-пака живут в секции `shaders` файла `config.yml` и
встраиваются прямо в `resourcepack.zip` при сборке пака. При `shaders.enabled: false`
ресурспак собирается без файлов шейдеров (включая `pack/shaders/`). Подробности —
[shader-effects.md](shader-effects.md).

### Проверка лицензии

При запуске и `/ds reload` плагин асинхронно делает тестовый запрос на
`license-check.primary-url` (altteam.ru). Если ответа нет — на `fallback-url`
(google.com), чтобы отличить недоступность сервера от отсутствия сети. Результат
пишется в лог; геймплей не блокируется.

### Миграция старых версий

При запуске `PluginFiles` удаляет устаревшие `campfires.yml`, `campfires/`,
`talents/`, `shaders.yml`, `pack-output/`, `shaderpack-output/` и `data/`, переносит
`data/global_state.yml` в `cache/global_state.yml`, дополняет старый `config.yml`
новыми ключами и переносит старые значения `shaders.yml` в секцию `shaders`.

## Проверка конфигов

- `/ds reload` — перечитать `config.yml`, `items`, `scripts`, пересобрать пак.
- `/ds pack` — принудительно пересобрать `resourcepack.zip`.
- `/ds bench` — проверить производительность интерпретатора.
- Ошибки парсинга пишутся в лог с именем файла и строкой.
