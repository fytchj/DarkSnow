# Регрессионные скрипты движка

Сценарии проверяют DarkScript и Denizen YAML без JUnit/MockBukkit — запуск на
реальном Purpur 26.3 через `/ds run` (лог сервера).

## Запуск

```bash
# тестовый стенд (отдельная папка, порт 25567, RCON 25576)
cp tests/scripts/* <server>/plugins/DarkSnow/scripts/
# в консоли/RCON:
ds reload
ds run engine_ds
ds run ENGINE_MAIN.yml 20
ds run engine_extra
ds run engine_extra_main
ds run engine_hooks
ds run engine_bad_break
ds run engine_denizen2
ds run engine_denizen3
ds run engine_denizen4
ds run engine_proc
ds run engine_events
ds run engine_features
```

Все сценарии, кроме `engine_bad_break`, должны выполниться без
`DarkScript error`/`Denizen script` предупреждений.

## Ожидаемые строки в логе

`/ds run engine_ds`:

```
call-result 11
first-over 9
no-return true
ds-loop 8
compound 12
neg -3 not true
join a-b-c len 3
callee got [one, two] / one-two      # из engine_callee
callee got [x, y] / x-y              # из engine_callee
engine ds done
```

`/ds run ENGINE_MAIN.yml 20` (имя с расширением и в верхнем регистре — проверка
регистронезависимого поиска):

```
engine test start
loop total=4
run result=34                         # вложенный run с wait и determine:
inner=big:7
inner2=small:2
server flag=6 global=6
flag condition ok
while counter=4
repeat                                x3
chance ok
args [20] first 20
calc=41
callee got [D1, D2] / D1-D2           # run_script из Denizen
```

`/ds run engine_extra`:

```
missing=false
ds function loop break ok
```

`/ds run engine_extra_main`:

```
unknown tag <foo.bar> stays
event entity= damage=
def sum=13
echoed=echo:hello
```

`/ds run engine_hooks` (мягкие хуки ModelEngine/MythicMobs; значения одинаковы
и без установленных плагинов, и при установленных, но отсутствующих
blueprint'/мобе):

```
hooks-entity true
mythic-spawn-missing true
mythic-not false
mythic-type-empty true
mythic-level-zero true
mythic-skill-false false
mythic-despawn-false false
model-exists-false false
model-spawn-false false
model-animate-false false
model-stop-false false
model-remove-false false
hooks done
```

`/ds run engine_bad_break`:

```
DarkScript error in 'engine_bad_break': break outside a loop
```

и НЕ должно быть строки `bad-break continued`.

`/ds run engine_denizen2`:

```
foreach a=1 idx=1
foreach b=2 idx=2
map total=3 a=1 size=2
cfg=demo:7
choose two
choose default
repeat-from=15
gone=2
adjust hp=10 max=40 glow=true
world-time=1000 weather=clear
flag now=5 exists=true tag=9 nested=5
flag later=0 exists=false
waituntil ok
waituntil timeout ok
denizen2 done
```

`/ds run engine_denizen3`:

```
assign=5 nnum=true str=5
time-tag ok
mods=test TEST 4 4
rot=90:15
teleport-pos=1:121:2
denizen3 done
```

`/ds run engine_denizen4` (`random-1/2/3` — одна из строк):

```
repeat-sum=15
foreach-index-sum=6
flag-plus=10
flag-minus=7
flag-removed=false
random-1              # или random-2 / random-3
tick=...
online=...
world-entities=...
spawn-x=...
denizen4 done
```

`/ds run engine_features` (нужны также `tests/blocks|furniture|glyphs|guis`,
скопированные в соответствующие папки `plugins/DarkSnow/`; тест занимает слоты
0,79,5 в мире игрока; строки `gui-open`/`close` появляются только при онлайн-игроке):

```
block-id=feature_ore type=NOTE_BLOCK
cleared=
glyph=<font:darksnow:default>...</font>
gui-open=true           # только с игроком
engine features done
```

`/ds run engine_proc`:

```
proc result=7
proc label=got:alpha:beta args=[] arg1=
```

`/ds run engine_events` (главный скрипт печатает `events script loaded`;
обработчики глобальных событий срабатывают на реальные события сервера —
например, при запуске `engine_denizen2` приходят `event entity spawn`,
`event entity death`, `event time`, `event weather`):

```
events script loaded
event entity spawn
event entity death
event time
event weather
```

## Что покрыто

- возврат значений функций (`let v = call f(...)`, `return` из цикла, `null` без return);
- `break`/`continue` в DarkScript-циклах и внутри функции, ошибка `break` вне цикла;
- составные присваивания `+= -= *= /=`, приоритет `not`, `join`/`split`/`len`;
- `run_script` с variadic-аргументами, списком и отсутствующим скриптом;
- Denizen: `foreach`/`while`/`repeat`/`chance`/`if`/`break`/`continue`;
- `flag server` (`++`, чтение, тег в условии), `run` с `wait`, `def:`, `determine:`
  и вложенным скриптом (`file/key`), теги `<args>`/`<arg1>`/`int(...)`;
- неизвестные теги остаются текстом, `<entity>`/`<context.damage>` → `event.*`;
- `definemap` (строка и блок), `foreach` по карте с `key:`/`as:`/`loop_index`,
  `choose`/`case`/`default`, `repeat ... from: as:`, `define x:remove`/`define remove x`,
  `adjust` (health/max_health/glowing/fire), `time set`, `weather`, `gamerule`,
  `flag ... expire:` с истечением, `waituntil` (условие и `max:`);
- процедуры `proc`/`determine`, аргументы `argN`/`args` внутри процедур и
  восстановление стека аргументов после возврата;
- вложенные теги в аргументах и тексте (`<server.flag[exp_<suffix>]=0>`,
  `<scores[a]>`, `<cfg[title]>`), значения по умолчанию `=default`;
- глобальные события Denizen YAML (`events:`) для 34 канонических триггеров;
- Denizen-команды `assign`, `teleport`, `rotate`, `face`, `launch`, `shoot`,
  `spawn`/`summon`, `strike`, `pull`, `inventory clear/add/remove` и
  модификаторы значений/тегов (`as_int`, `as_string`, `uppercase`, `lowercase`,
  `is_number`, `round`, `abs`, `floor`, `ceil`, `contains`, `split`, `join`, `default`);
- регистронезависимый поиск скрипта с расширением;
- Oraxen-механики: кастомный блок note_block (PDC, `set_custom_block`,
  `custom_block_id`, очистка маркера при `set_block`), глифы (`glyph`),
  GUI (`open_gui`/`close_gui`, действия слотов `[give]`/`[open]`/`[close]`);
- мягкие хуки `model_*`/`mythic_*`: безопасные нейтральные значения при
  отсутствии плагинов/blueprint'ов/мобов (активные ветки проверены вручную на
  стенде с ModelEngine R4.1.1 и MythicMobs 5.14.0).
