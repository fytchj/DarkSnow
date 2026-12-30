# DarkScript — справочник синтаксиса

Скрипты лежат в `plugins/DarkSnow/scripts/**/*.ds` и перечитываются командой `/ds reload`.
Выполнение: `/ds run <script> [args...]` (основная часть скрипта) или через способности предмета.

## Основы

- Блоки задаются отступом (пробелы; табуляция = 4 пробела).
- Комментарии: `#` до конца строки.
- Строки: `"..."` или `'...'`, экранирование `\"`, `\\`, `\n`, `\t`, `\$`.
- Интерполяция: `"Души: ${souls}/10"`. Выражение внутри `${...}` компилируется при загрузке.
- Числа, `true`, `false`, `null`, списки `[1, 2, 3]`.

## Операторы

`+ - * / %`, сравнения `< <= > >= == !=`, логические `and`/`&&`, `or`/`||`, `not`/`!`.
`+` со строкой выполняет конкатенацию. Унарный `!` связывается тесно, а `not` —
слабее сравнений: `not a == b` читается как `not (a == b)`.

## Переменные и свойства

```
set x = 10
let name = "Артас"
x = x + 1
x += 5          # составные присваивания: += -= *= /= %=
let total = call add_twice(3, 4)
say "Привет, ${player.name}! total=${total}"
```

Присваивание создаёт/меняет переменную в текущей области видимости (функция имеет свою область).
`set`, `let` и запись `x = ...` взаимозаменяемы; `let v = call f(...)` сохраняет
результат функции (см. ниже). `+= -= *= /= %=` вычисляют правую часть и применяют
оператор к текущему значению переменной.
Чтение свойств — только по белому списку:

- `player`, `target`, `item`, `event`, `ability`, `args`, `arg1`, `arg2`, ...
- сущность: `name`, `health`, `max_health`, `location`, `eye_location`, `dead`, `type`, `uuid`, `world`, `sneaking` (игрок), `food_level` (игрок), `absorption` (игрок)
- локация: `x`, `y`, `z`, `yaw`, `pitch`, `world`, `block_x`, `block_y`, `block_z`
- предмет: `id`, `type`, `amount`, `name`
- `event.*` — данные события (`damage`, `cause`, `entity`, `damager`, `location`)
- `ability.*` и плейсхолдеры способности как переменные (`damage`, `chance`, ...)

`target` может быть `null` — проверяйте `target != null`.

## Управление

```
if условие:
    ...
elif другое_условие:
    ...
else:
    ...

for value in list:
    ...

while condition:
    ...

wait 20          # приостановить скрипт на 20 тиков (объединение wait в одном тике)
wait(20)

break           # выйти из ближайшего цикла (вне цикла — ошибка времени выполнения)
continue        # перейти к следующей итерации ближайшего цикла
return          # выйти из функции (null) или остановить скрипт
return x * 2    # вернуть значение из функции (или остановить скрипт со значением)
```

`break`/`continue` не пересекают границу функции или вложенного `run`-скрипта:
`break` внутри функции всегда относится к циклу этой функции, а не вызывающего кода.

## Функции и события

```
function greet(name):
    say "Привет, ${name}"
    wait 5
    say "Пока, ${name}"

call greet("Артас")

function add_twice(a, b):
    return a + b * 2

function first_over(limit):
    for value in [1, 4, 9, 12]:
        if value > limit:
            return value
    return 0

let r = call add_twice(3, 4)     # r == 10
let f = call first_over(5)       # f == 9
got = call add_twice(1, 2)       # тоже работает: присваивание = call f(...)

on item_right_click:
    say "ПКМ!"
```

Функции скрипта вызываются оператором `call name(...)`; результат можно сохранить
через `let v = call name(...)`, `set v = call name(...)` или `v = call name(...)`.
Если функция завершилась без `return` (или `return` без выражения), переменная
получает `null`. В позиции инструкции также допускается bare-вызов `name(...)` —
он трактуется как вызов функции скрипта (совместимость со старыми скриптами).
В выражениях по-прежнему доступны только встроенные функции; вызов функции
скрипта в выражении требует отдельной инструкции `= call`.

Вызов функции, содержащий `wait`, приостанавливает всё исполнение и продолжает
его с того же места через планировщик; возвращаемое значение корректно
доходит до `resultVariable` даже при `return` из цикла или после `wait`.

События (`on <trigger>:` или в `trigger:` способности):

- `item_right_click`, `item_left_click`
- `item_sneak_right_click`, `item_sneak_left_click`
- `item_hit_entity`, `player_attack`, `player_damaged`, `player_kill`
- `player_swap_hand`, `player_sneak_swap_hand`
- `player_sneak`, `player_jump`, `player_consume`
- `item_damage`, `item_break`
- `block_break`, `block_place`
- `player_death`, `player_respawn`
- `projectile_hit`

## Встроенные функции (белый список)

| Функция | Описание |
|---|---|
| `say(text)` | сообщение игроку (MiniMessage) или в лог консоли |
| `actionbar(text)` | сообщение над хотбаром |
| `damage(entity, amount [, source])` | нанести урон |
| `heal(entity, amount)` | вылечить |
| `particle(type, location [, count, spread, speed])` | облако партиклов |
| `ring(type, location, radius, points)` | кольцо партиклов по горизонтали |
| `sound(name, location [, volume, pitch])` | звук (`block.glass.break`, `entity.wither.spawn`, ...) |
| `potion(entity, effect, ticks [, amplifier])` | эффект зелья (`slowness`, `mining_fatigue`, ...) |
| `velocity(entity, x, y, z)` | задать скорости |
| `push(entity, power)` | оттолкнуть от игрока |
| `teleport(entity, location)` | телепортировать |
| `summon(type, location)` | заспавнить сущность (`zombie`, ...) |
| `lightning(location)` | эффект молнии без урона/огня |
| `loc(x, y, z)` | локация в мире игрока (или первого мира) |
| `offset(location, dx, dy, dz)` | смещение локации |
| `distance(a, b)` | расстояние между локациями/сущностями |
| `entities_near(location, radius)` | список живых сущностей рядом (без игрока) |
| `nearest_entity(location, radius)` | ближайшая живая сущность или `null` |
| `ray_target(entity, range)` | сущность на линии взгляда (с учётом блоков) |
| `ray_block(entity, range)` | блок на линии взгляда или `null` |
| `line_of_sight(from, to)` | есть ли прямая видимость между точками |
| `entity_category(entity)` | `peaceful` / `neutral` / `hostile` / `boss` |
| `soul_cap(entity)` | лимит душ с источника: 1 / 2 / 9999 |
| `is_boss`, `is_player`, `is_monster`, `is_animal` | проверки типа сущности |
| `entity_velocity(entity)` | `[x, y, z]` |
| `entity_state_get/set`, `entity_state_add` | состояние на сущности (PDC, исчезает с ней) |
| `state_add` | прибавить к состоянию игрока |
| `global_state_get/set` | общее состояние плагина (в памяти) |
| `give_item(player, id [, amount])`, `count_item`, `take_item` | работа с предметами DarkSnow |
| `item_in_hand(player [, offhand])` | предмет в руке |
| `block_type(location)`, `set_block`, `break_block` | работа с блоками |
| `set_custom_block(location, id)`, `custom_block_id(location)` | поставить/прочитать кастомный блок (`blocks/*.yml`) |
| `glyph(id)` | символ глифа `:id:` (`glyphs/*.yml`) для вставки в текст |
| `open_gui(player, id)`, `close_gui(player)` | открыть/закрыть GUI (`guis/*.yml`), возвращает `true`/`false` |
| `set_health`, `kill`, `set_fire`, `clear_potions`, `has_potion` | здоровье и эффекты |
| `wave(type, center, start, end, ticks [, points, rings, y])` | плавная расходящаяся волна (ease-out) |
| `beam(type, from, to, points [, spread])` | луч из партиклов |
| `helix(type, center, radius, height, points [, turns])` | спираль |
| `sphere(type, center, radius [, points])` | сфера из партиклов |
| `tell(player, text)`, `broadcast(text)`, `title(...)`, `log(text)` | адресные/общие сообщения, тайтл, лог |
| `explosion(location, power [, fire, break_blocks])` | взрыв (по умолчанию без огня и разрушений) |
| `feed(player, amount)` | изменить сытость |
| `clamp`, `lerp`, `sign`, `atan2`, `hypot`, `pi` | математика |
| `join`, `split`, `replace`, `substring`, `contains`, `starts_with`, `ends_with` | строки |
| `list_add`, `list_contains`, `list_remove` | списки |
| `world_time()`, `is_daytime()` | время мира |
| `random(min, max)`, `irandom(min, max)`, `chance(percent)` | случайные числа |
| `sin/cos/sqrt/floor/ceil/round/abs/min/max`, `len`, `upper`, `lower`, `str`, `int` | математика и строки; `len` работает для строк, списков и массивов |
| `state_get(key [, default])`, `state_set(key, value)` | персональное состояние игрока (PDC) |
| `papi(text)` | развернуть PlaceholderAPI-плейсхолдеры для игрока |
| `model_spawn(entity, model_id [, scale, hide_base])` | прикрепить модель ModelEngine (по умолчанию `scale=1.0`, `hide_base=true`) |
| `model_remove(entity [, model_id])` | убрать модель или все модели (без `model_id` / `"*"`) |
| `model_animate(entity, model_id, animation [, speed, lerp_in, lerp_out, force])` | запустить анимацию (`speed=1`, `lerp_in/out` в тиках, `force=true`) |
| `model_stop(entity, model_id [, animation [, immediate]])` | остановить анимацию или все (`"*"`); `immediate=false` — плавно |
| `model_exists(entity [, model_id])` | есть ли у сущности модель ModelEngine (или конкретная модель) |
| `mythic_spawn(type, location [, level])` | заспавнить MythicMobs-моба, вернуть сущность или `null` |
| `mythic_skill(entity, skill)` | применить MythicMobs-скилл к сущности |
| `mythic_is_mob(entity)` | является ли сущность MythicMobs-мобом |
| `mythic_mob_type(entity)` | внутреннее имя типа моба или `""` |
| `mythic_level(entity)` | уровень моба или `0` |
| `mythic_despawn(entity)` | удалить моба через MythicMobs |
| `run_script(name [, arg...])`, `run_script(name, [args])`, `run_script(player, name [, arg...])` | запустить другой скрипт (.ds или Denizen YAML) в новом независимом `Execution`; аргументы доступны как `args`/`arg1`/`arg2`..., возвращает `true`, если запуск начался, и `false`, если скрипт не найден |
| `item_id()` | id предмета в руке/контексте |
| `has_permission(node)` / `has_permission(player, node)` | проверка права игрока (по умолчанию — текущего игрока контекста) |

Песочница: нет рефлексии, файлового I/O, сети и произвольных методов Bukkit. Лимит шагов
на один запуск/тик — 100 000, таймаут — `performance.script-timeout-ms` (по умолчанию 50 мс).
Неизвестный id в `give_item` даёт понятную ошибку `Unknown item '<id>'`, а `join` с пустым
списком возвращает пустую строку.

## Хуки ModelEngine и MythicMobs

Подключаются мягко (`softdepend` + рефлексия) и не требуют установки этих
плагинов: без них `model_*` всегда возвращают `false`, а `mythic_spawn` — `null`,
`mythic_is_mob`/`mythic_despawn`/`mythic_skill` — `false`, `mythic_mob_type` — `""`,
`mythic_level` — `0`. Полное описание и ограничения — [hooks.md](hooks.md).

```dark
let boss = mythic_spawn("FrostGiant", player.location, 10)
if boss != null and mythic_is_mob(boss):
    say "Босс: ${mythic_mob_type(boss)} ур. ${mythic_level(boss)}"
    if model_spawn(boss, "frost_giant", 1.2):
        model_animate(boss, "frost_giant", "spawn", 1.0, 2, 4, true)
        wait 40
        model_animate(boss, "frost_giant", "attack", 1.2, 3, 5, true)
    mythic_skill(boss, "frost_nova")
```

- `model_spawn(entity, model_id [, scale [, hide_base]])` — `hide_base` по
  умолчанию `true` (ванильная сущность скрывается); `model_id` — имя blueprint
  ModelEngine в нижнем регистре.
- `model_animate(..., speed, lerp_in, lerp_out, force)` — `lerp_in`/`lerp_out` в
  тиках, `force` по умолчанию `true`.
- `model_stop(entity, model_id)` без имени анимации (или с `"*"`) останавливает
  все анимации; `immediate=true` — без плавного затухания.
- `model_remove(entity)` без `model_id` снимает все модели и возвращает
  ванильную видимость сущности.

## Имена и кэш скриптов

- Поиск скрипта регистронезависим; расширение `.ds`/`.yml`/`.yaml` и ведущий `./`
  в имени можно опускать (`/ds run tests/smoke`, `run_script("Engine_Main")`).
- В `scripts/**` ищутся `.ds`, `.yml`, `.yaml` (до 4 уровней вложенности). Если
  несколько файлов дают одно имя, в лог пишется предупреждение о перезаписи.
- `ScriptRegistry` кэширует скомпилированный AST по mtime/размеру; неизменившиеся
  файлы не парсятся повторно при `/ds reload`.

## Denizen YAML

Кроме `.ds`, движок загружает Denizen-подобные `scripts/**/*.yml` и компилирует
их в тот же AST: `narrate`, `define`, `flag`, `if`/`else if`/`else`, `foreach`,
`while`, `repeat`, `chance`, `wait`, `break`/`continue`, `run ... determine:`,
`play sound`, прямые builtins, теги `<player.name>`, `<context.*>`,
`<server.flag[...]>`, `<util.random.int[a..b]>` и события `events:`.
Подробности и таблица соответствий — [denizen.md](denizen.md).

## PlaceholderAPI

DarkSnow мягко подключается к PlaceholderAPI (`softdepend`), если он установлен.
Плейсхолдеры `%...%` разрешаются для конкретного игрока:

- в `display-name` и `lore` предмета при выдаче через `/ds give` / `give_item`;
- в строковых значениях `placeholders` предмета и способности;
- в тексте `say`, `actionbar`, `tell`, `broadcast`, `title`;
- явно через `papi("...")`;
- в script-функциях без игрока плейсхолдеры остаются как есть.

Пример предмета:

```yaml
papi_sword:
  material: IRON_SWORD
  display-name: "<gray>Клинок <white>%player_name%</white></gray>"
  lore:
    - "<gray>Онлайн: %server_online%</gray>"
  placeholders:
    bonus: 3
  script: papi_sword
```

## Способности в `items/*.yml`

```yaml
awakened_lichblade:
  # ...
  script: awakened_lichblade          # скрипт по умолчанию
  abilities:
    soul_reaper:
      trigger: on_item_right_click
      function: ability_soul_reaper   # функция в скрипте
      cooldown: 8s                    # 8s | 500ms | 20t | число = секунды
      cooldown-group: weapons         # общий кулдаун для группы способностей
      require-target: true
      condition: "player.food_level >= 6"  # выражение; иначе способность не запускается
      placeholders:
        damage: 4
```

- `script` у способности переопределяет `script` предмета.
- Если `function` не указан, запускается обработчик `on <trigger>:` из скрипта.
- `placeholders` доступны в скрипте как переменные и через `ability.*`.
- `condition` — выражение DarkScript, проверяемое до кулдауна и запуска; PAPI можно
  вызвать внутри выражения: `condition: "papi('%player_name%') == 'Steve'"`.
- `cooldown-group` — общий ключ кулдауна для нескольких способностей/предметов.
- `require-target: true` — способность не запускается без цели в зоне видимости.
- Смена руки (`F`) для предмета со способностью на `player_swap_hand` / `player_sneak_swap_hand`
  отменяется, чтобы предмет остался в основной руке.

## Визуальные эффекты

Эффекты вне модели — партиклы и звуки. Для расходящихся ударных волн используйте
`wave(...)`: анимация идёт по ease-out кривой (быстрый старт, плавное затухание),
а несколько колец за тик убирают «дырки» между кадрами. `beam`, `helix`, `sphere`
дают луч, спираль и сферу.

Экранные шейдерные эффекты (`shader`, `shake`, `flash`, `tint`) и клиентский мод
удалены; логика `ShaderEffects` оставлена только комментарием в коде.

## Мировые шейдеры Iris

Мировой шейдерпак (тени, облака, холодная цветокоррекция) настраивается в секции
`shaders` файла `config.yml` и встраивается прямо в `resourcepack.zip` при сборке
пака. При `shaders.enabled: false` файлы шейдеров (включая `pack/shaders/`) в пак
не попадают. Подробности — [shader-effects.md](shader-effects.md).

## Производительность

- AST компилируется при загрузке; `ScriptRegistry` переиспользует скомпилированные скрипты,
  если не изменились mtime/размер.
- `wait` не создаёт отдельную задачу Bukkit: все продолжения одного тика обрабатываются
  одним циклом планировщика.
- `wave` анимируется одним тик-таском `EffectScheduler`, без `wait`-фреймов на каждый кадр.
- Строковые `${...}` интерполируются по заранее скомпилированным частям.
- Лимит шагов на срез — 100 000, таймаут — `performance.script-timeout-ms` (50 мс).
