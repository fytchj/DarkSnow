# Миграция Oraxen/Nexo → DarkSnow

DarkSnow — самостоятельный плагин с предметами/рецептами в YAML и скриптовым
движком DarkScript. Миграция выполняется вручную: форматы YAML похожи, но не
идентичны. Полного импорта конфигов Oraxen/Nexo нет.

## 1. Предметы

| Oraxen/Nexo | DarkSnow |
|---|---|
| `material` | `material` |
| `displayname` | `display-name` |
| `lore` | `lore` |
| `CustomModelData` | `custom-model-data` |
| `item_model` | `item-model` |
| `unbreakable` | `unbreakable` |
| `enchantments` | `enchantments` |
| `attributes` | `attributes` |
| `Pack` / `pack` | `pack/` + `item-model` |
| `armor` | `armor` + `equipment` |
| `durability` | `durability` / `armor.durability` |
| `block` | не поддерживается |

Пример:

```yaml
# Oraxen
my_sword:
  material: DIAMOND_SWORD
  displayname: "<gradient:#7dd3fc:#3b82f6>Клинок</gradient>"
  lore:
    - "<gray>Ледяной.</gray>"
  CustomModelData: 1001
```

```yaml
# DarkSnow
my_sword:
  material: DIAMOND_SWORD
  display-name: "<gradient:#7dd3fc:#3b82f6>Клинок</gradient>"
  lore:
    - "<gray>Ледяной.</gray>"
  item-model: "darksnow:my_sword"
  custom-model-data: 1001
```

Ресурсы:

```
Oraxen:   plugins/Oraxen/pack/textures/item/my_sword.png
DarkSnow: plugins/DarkSnow/pack/textures/item/my_sword.png
```

Модель предмета генерируется автоматически из `pack/models/item/<id>.json` или
использует `item-model`. Рецепты переносятся в поле `recipes` (см. yaml-schema.md).

## 2. Способности

Механики Oraxen/Nexo заменяются `abilities` + DarkScript:

```yaml
my_sword:
  script: my_sword
  abilities:
    cast:
      trigger: on_item_right_click
      function: cast
      cooldown: 8s
      require-target: true
      placeholders:
        damage: 4
```

```dark
function cast():
    say("<#7dd3fc>Удар!</#7dd3fc>")
    damage(target, damage)
    particle("snowflake", target.location, 20, 0.5, 0.02)
```

Триггеры: `item_right_click` / `on_item_right_click`, `item_left_click`,
`item_sneak_right_click`, `item_hit_entity`, `player_attack`, `player_damaged`,
`player_kill`, `player_swap_hand`, `player_sneak`, `player_jump`,
`player_consume`, `item_damage`, `item_break`, `block_break`, `block_place`,
`player_death`, `player_respawn`, `projectile_hit`.

## 3. Скрипты

| Denizen | DarkScript |
|---|---|
| `- narrate "..."` | `say("...")` |
| `- if <player.health> < 10:` | `if player.health < 10:` |
| `- foreach <list> as:item:` | `for item in list:` |
| `- wait 2s` | `wait 40` (тики) |
| `- damage <target> 4` | `damage(target, 4)` |
| `- define x 1` | `set x = 1` |
| `- run <script>` | `call function()` / `/ds run` |

Denizen YAML-скрипты (`scripts/**/*.yml`) поддерживаются нативно в объёме
[denizen.md](denizen.md); полный набор команд/тегов Denizen не гарантируется.

## 4. Ресурспак и шейдеры

1. Скопируйте текстуры в `plugins/DarkSnow/pack/textures/item/`.
2. Модели — в `plugins/DarkSnow/pack/models/item/`.
3. Броню — в `pack/textures/entity/equipment/humanoid/` (или `humanoid_leggings/`).
4. При необходимости настройте `shaders` в `config.yml`; при
   `shaders.enabled: false` пак собирается без шейдеров.
5. Выполните `/ds pack` — готовый пак лежит в `plugins/DarkSnow/resourcepack.zip`
   (или по пути из `resource-pack.generation.output`).

## 5. PlaceholderAPI

PlaceholderAPI работает в `display-name`, `lore`, `placeholders`, сообщениях и
`papi("...")` в скриптах/условиях.

## 6. Команды

| Oraxen/Nexo | DarkSnow |
|---|---|
| `/oraxen give` | `/ds give` |
| `/oraxen reload` | `/ds reload` |
| `/nexo pack` | `/ds pack` |
| — | `/ds run` |
| — | `/ds bench` |

Клиентский мод, `DarkSnowClient`, костры, таланты и VRX Clans больше не
используются. Удалите старый `DarkSnowClient-*.jar` из `plugins/` при обновлении.

## 7. Ограничения

- Кастомные блоки, мебель, глифы и GUI пока не поддерживаются.
- Механики Oraxen/Nexo нужно переписать на DarkScript/Denizen YAML.
- Denizen YAML покрывает рабочее подмножество языка, а не все возможности Denizen.

## Чек-лист миграции

- [ ] Перенести `items/*.yml`, заменить имена полей, добавить `recipes` при необходимости.
- [ ] Перенести текстуры/модели в `pack/`.
- [ ] Переписать механики в `scripts/*.ds`.
- [ ] Настроить `abilities` и триггеры.
- [ ] Проверить `/ds reload`, `/ds pack`, `/ds give`.
- [ ] Проверить PAPI-плейсхолдеры и шейдеры в `config.yml`.
- [ ] Удалить старый `DarkSnowClient-*.jar` и устаревшие файлы (плагин чистит их сам).
