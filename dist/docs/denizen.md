# Denizen YAML в DarkSnow

DarkSnow компилирует Denizen-подобные YAML-скрипты напрямую в собственный AST и
исполняет их тем же интерпретатором DarkScript. Это не мост к плагину Denizen:
Denizen на сервере не нужен, а скрипты получают общий планировщик `wait`, кэш
AST по mtime/размеру, лимит шагов (100 000) и таймаут (`performance.script-timeout-ms`).

Legacy-модуль `denizen-hook` остаётся только как пустая заготовка и в обычную
сборку не входит; вся поддержка YAML теперь в `core/script/denizen`.

## Где лежат скрипты и как называются

`plugins/DarkSnow/scripts/**/*.yml` и `*.yaml` (рядом с `*.ds`). Имя скрипта —
путь без расширения; для файла с несколькими верхнеуровневыми скриптами первый
получает имя файла, остальные — `<файл>/<ключ>` (например `engine_helper/engine_inner`).
Поиск регистронезависим: `/ds run ENGINE_MAIN.yml`, `/ds run engine_main` и
`run_script("engine_main")` находят один и тот же скрипт. Если два файла дают
одинаковое имя, в лог пишется предупреждение `Script '<имя>' in <файл> overwrites '<файл>'`.

## Структура

```yaml
my_script:
  type: task
  script:
    - narrate "Привет, <player.name>!"
    - define souls:<player.flag[souls]>
    - if <souls> < 10:
      - narrate "Душ мало: <souls>"
    - else if <souls> < 30:
      - narrate "Уже неплохо: <souls>"
    - else:
      - narrate "Сила душ велика: <souls>"
    - foreach [1, 2, 3] as:n:
      - narrate "Шаг <n>"
    - wait 10t
  events:
    player breaks block:
      - narrate "Блок разрушен: <event.block_type>"
```

Также поддерживается файл без обёртки (`type` / `script` / `events` на верхнем
уровне) — он получает имя по пути файла. Блоки команд — YAML-списки; ветвления,
циклы и `chance` — YAML-mapping с ключом-заголовком (`if <cond>:`,
`foreach <list> as:<var>:`, `while <cond>:`, `repeat <n>:`, `chance <p>%:`).
Строки `if`/`else if`/`else` могут идти подряд с одинаковым отступом.

## Команды

| Denizen | Результат |
|---|---|
| `narrate "текст"` | `say` (консоль — в лог) |
| `narrate <player> "текст"`, `tell <player> "текст"` | `tell` |
| `chat "текст"` | синоним `narrate` |
| `debug ...` / `log "текст"` | `log` |
| `actionbar "текст"` / `broadcast "текст"` | одноимённые builtins |
| `define name:value` (или `define name value`) | переменная; значение — литерал, тег или выражение DarkScript с тегами (`define total:<a> + <b>`) |
| `assign name:value` | синоним `define` (совместимость с Denizen 1.2+) |
| `teleport <location>` / `teleport <entity> <location>` / `teleport <location> as:<player>` | телепорт игрока/сущности через `teleport_self` / `teleport` |
| `inventory clear [target]` | очистить инвентарь игрока (`inventory_clear`) |
| `inventory add item:<id> quantity:<n> [to:<player>]` | выдать предмет (`give_item`) |
| `inventory remove item:<id> quantity:<n> [from:<player>]` | забрать предмет (`take_item`) |
| `rotate <entity> <yaw> <pitch>` | повернуть сущность |
| `face <entity> <location>` | повернуть сущность к точке |
| `launch <entity> <x> <y> <z>` | задать вектор скорости (`velocity`) |
| `shoot <entity> <projectile> <speed> [spread]` | выстрелить снарядом (`arrow`, `snowball`, ...) |
| `spawn <entity> <location>` | заспавнить сущность (синоним `summon`) |
| `strike <location>` | молния-эффект (синоним `lightning`) |
| `pull <entity> <power>` | притянуть сущность к игроку |
| `flag player\|target\|server key:value` / `flag player key` | запись/чтение состояния (`state_set` / `state_get`, default `0`) |
| `flag player\|target\|server key:++` / `:--` / `:+N` / `:-N` / `key:remove` | инкремент/декремент, запись и удаление (`state_add`, `entity_state_add`, `global_state_*`) |
| `wait 10t` / `wait 2s` / `wait 500ms` / `wait 1m` / `wait` | пауза в тиках (`wait` без аргумента = 1 тик); поддерживается `wait(<expr>)` |
| `if ...:` / `else if ...:` / `else:` | `if` / `elif` / `else`; также `else_if` и `elif` |
| `foreach <list> as:<var>:` | `for` (опционально `key:<k>` для карт и `index:<i>`) |
| `while <cond>:` | `while` |
| `repeat <n>:` | цикл на `n` повторений (опционально `as:<var>`, `from:<m>`) |
| `random:` | выполнить одну случайную ветку из списка |
| `chance <p%>:` | `if chance(p)` (знак `%` можно опустить) |
| `break` / `continue` | выход из ближайшего цикла / следующая итерация; вне цикла — ошибка |
| `run <script> [args...]` | вложенный запуск в том же `Execution` (см. ниже) |
| `determine <expr>` / `return <expr>` | вернуть значение вызывающему `run ... determine:var` |
| `stop`, `return`, `determine` | выйти из скрипта (значение `null`) |
| `play sound ...`, `play particle ...` | `sound`, `particle` |
| `<любой builtin DarkScript> ...` | прямой вызов builtin по имени (полный список — в [syntax.md](syntax.md)); `give_item`, `damage`, `heal`, `teleport`, `feed`, `explosion`, `lightning`, `summon`, `velocity`, `push`, `run_script` и т.д. |
| `inject`, `yield`, `queue`, `note` | игнорируются |

Неподдерживаемая команда не ломает скрипт: она пропускается с предупреждением в лог
(`Denizen script '<имя>': Unsupported command skipped: '...'`).

### `run`: вложенные скрипты, аргументы и возврат значения

```yaml
main:
  type: task
  script:
    - run helper 3 4 determine:got
    - narrate "получили <got>"
    - run helper/choose 7 def:bonus:2 as:<player> determine:choice
    - narrate "выбор <choice>"

helper:
  type: task
  script:
    - wait 2t
    - determine <arg1> * 10 + <arg2>
```

- `<script>` — имя скрипта (без расширения, регистр не важен).
- Позиционные аргументы после имени доступны как `<args>` (список), `<arg1>`, `<arg2>`, ...;
  `run_script` / `args` внутри скрипта также видят их через `args()` / `arg1`.
- `def:name:value` или `def:name=value` задаёт локальную переменную скрипта до запуска
  (значение — выражение с тегами). `path:...` игнорируется (у DarkSnow нет path-скриптов).
- `as:<player>` выполняет скрипт от имени другого игрока (меняется контекст `player`).
- `determine:<var>` добавляет переменную в область вызывающего скрипта и записывает в неё
  результат `determine`/`return`; если вложенный скрипт завершился без значения (`stop`,
  конец тела), переменная получает `null`. После `run ... determine:got` тег `<got>`
  распознаётся в последующих строках этого же скрипта.
- `run` не создаёт новый поток и не сбрасывает лимиты: вложенный скрипт исполняется
  кадрами `RunScriptFrame` внутри того же `Execution`, поэтому `wait` внутри него работает
  и сохраняет стек вызовов. `break`/`continue` внутри вложенного скрипта не выходят за его
  границы, `return`/`determine` возвращают управление вызывающему.
- Для «запустить и забыть» (новый независимый `Execution`, результат `true/false`)
  используйте builtin `run_script(...)`.

## Теги

Теги `<...>` в тексте (`narrate`, `title`, `actionbar`, ...) превращаются в
интерполяцию DarkScript `${...}`, а в условиях/значениях — в выражения.
Тег не должен содержать пробелов.

| Denizen | DarkScript |
|---|---|
| `<player.name>`, `<player.health>`, `<player.location.x>`, `<target.*>` | те же выражения |
| `<context.entity>`, `<context.location>`, `<context.damage>`, `<context.cause>`, `<context.block_type>` | `event.*` |
| `<entity>`, `<damager>`, `<victim>`, `<damage>`, `<cause>`, `<block_type>`, `<location>` | `event.*` (если имя не переопределено `define`/`foreach`/`flag`) |
| `<player.flag[key]>`, `<target.flag[key]>`, `<server.flag[key]>` | `state_get("key", 0)`, `entity_state_get(target, "key", 0)`, `global_state_get("key", 0)` |
| `<player.flag[key]=default>` и аналоги с `target.`/`server.` | то же с указанным значением по умолчанию (число/строка/`true`/`false`) |
| `<player.has_permission[node]>` | `has_permission(player, "node")` |
| `<player.item_in_hand>`, `<player.item_in_offhand>` | `item_in_hand(player)`, `item_in_hand(player, true)` |
| `<player.*>`, `<target.*>`, `<item.*>`, `<event.*>`, `<ability.*>` | те же выражения |
| `<args>`, `<arg1>`, `<arg2>`, ... | `args`, `arg1`, `arg2`, ... (каждый аргумент — отдельная переменная) |
| `<server.tps>`, `<server.current_tick>`, `<server.online_players_count>` | серверные метрики |
| `<world.entities>`, `<world.players>`, `<world.spawn_location>`, `<world.sea_level>` | мир: списки и точка спавна |
| `<player.inventory_size>`, `<player.location.block_type>`, `<player.location.chunk_x>` | инвентарь и локация игрока |
| `<util.random.int[1..5]>` | `irandom(1, 5)` |
| `<util.time.now>`, `<util.now>` | текущее время в миллисекундах |
| `.to_lowercase` / `.to_uppercase` | синонимы `.lowercase` / `.uppercase` |
| `.is_number`, `.round`, `.abs`, `.floor`, `.ceil` | числовые модификаторы тегов |
| `.as_location`, `.as_entity`, `.as_player` | приведение значения к объекту (строка `x,y,z` → локация, UUID/name → сущность/игрок) |
| `<name>`, где `name` задан через `define`/`flag`/`foreach`/`run ... determine:` | переменная `name` |

Важно: `define`, чтение `flag` и `determine:` регистрируют имя переменной во время
компиляции, поэтому используйте тег после объявления (как в обычном скрипте).
Неизвестные теги (`<foo.bar>`) остаются в тексте как есть.

## События

`events:` регистрируются глобально (без привязки к предмету) через
`DenizenEventBridge`; в событии `player` — игрок-инициатор, `target` — цель/жертва,
доступны переменные `event.*`. Алиасы:

| Denizen event | Триггер DarkScript |
|---|---|
| `player breaks block` | `block_break` |
| `player places block` | `block_place` |
| `player attacks`, `player attacks entity` | `player_attack` |
| `player is damaged` | `player_damaged` |
| `player kills entity`, `player kills` | `player_kill` |
| `player dies` | `player_death` |
| `player respawns` | `player_respawn` |
| `player consumes item` | `player_consume` |
| `player jumps` / `player sneaks` | `player_jump` / `player_sneak` |
| `projectile hits` | `projectile_hit` |
| `player right clicks`, `player right clicks block`, `player right clicks entity` | `item_right_click` (при shift — `item_sneak_right_click`) |
| `player left clicks`, `player left clicks block`, `player left clicks entity` | `item_left_click` (при shift — `item_sneak_left_click`) |
| `player swaps hands`, `player swaps hand items` | `player_swap_hand` |
| `player sneak swaps hands` | `player_sneak_swap_hand` |

Также принимаются канонические имена DarkScript (`block_break`, `player_attack`, ...).
Модификаторы вида `priority:high`, `chance:50` в имени события отбрасываются.
Событие с телом-обёрткой `script:` тоже поддерживается.

Защита от рекурсии: `ScriptDamage` подавляет повторный запуск глобальных событий
урона/смерти/ломания/установки блока, если они вызваны builtin'ами скрипта
(`damage`, `kill`, `break_block`, ...). Урон от снаряда игрока определяется по
стрелявшему.

## Переменные события

В `event.*` (и через теги `<context.*>`, `<entity>`, ...) доступны:
`entity` (цель/жертва), `damager`, `damage`, `cause`, `location`,
`block_type` (для блоков/снарядов). Для `PlayerInteractEvent` без блока
`location` — локация игрока, `entity = null`.

## Отличия от полного Denizen

- Поддерживается основной набор команд/тегов для серверных сценариев (включая
  `proc`, `adjust`, `switch`, `choose`, `waituntil`, телепорт/поворот/стрельбу,
  базовые `inventory clear/add/remove`); нет world/entity/NPC-скриптов, полного
  API инвентарей (слоты/экипировка по слотам), очередей и `queue`-механик
  Denizen. Новые команды добавляются в `DenizenScriptLoader` и `Builtins`.
- Нет рефлексии и I/O: всё исполняется через белый список builtins DarkScript.
- `flag server` (`global_state_*`) сохраняется в `cache/global_state.yml` и
  переживает перезапуск сервера; `flag player`/`flag target` хранятся в PDC.
- `scheduling`/`queue`-механики заменены единым планировщиком `wait`.
- `path:` в `run` не поддерживается (игнорируется) — у DarkSnow плоский список
  именованных скриптов.

## Проверено на стенде

Регрессионные сценарии (21.12.2026, Purpur 26.3) подтвердили:

- `foreach`/`while` с `break`/`continue`, `repeat 3`, `chance 100%`;
- `if`/`else if`/`else`, `flag server` (`++`, чтение, `server.flag[...]` в условии);
- вложенный `run` с `wait` и `determine:` (результат `34`, ветвления `big:7`/`small:2`),
  `def:x:... def:y:...`, `<args>`, `<arg1>`, `int(<arg1>) * 2 + 1`;
- `run_script` из Denizen, неизвестные теги остаются текстом, `<entity>`/`<context.damage>`
  преобразуются в `event.*`.
