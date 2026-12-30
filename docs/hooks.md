# Мягкие хуки DarkSnow

DarkSnow не требует других плагинов, но умеет подключаться к ним через
`softdepend` и рефлексию. Никаких compile-time зависимостей и общих классов нет:
если плагин не установлен или его API недоступно, хук молчит, а builtins
возвращают нейтральные значения (`false`, `""`, `0`, `null`).

`plugin.yml`:

```yaml
softdepend: [ PlaceholderAPI, ModelEngine, MythicMobs ]
```

| Плагин | Класс хука | Что использует | Где применяется |
|---|---|---|---|
| PlaceholderAPI | `hooks/PapiHook` | `me.clip.placeholderapi.PlaceholderAPI` | предметы, сообщения, `papi(...)` |
| ModelEngine R4.x | `hooks/ModelEngineHook` | `com.ticxo.modelengine.api.ModelEngineAPI` | builtins `model_*` |
| MythicMobs 5.x | `hooks/MythicMobsHook` | `io.lumine.mythic.bukkit.MythicBukkit` | builtins `mythic_*` |

Хуки загружаются в `DarkSnowCore.enable()` до создания `Builtins` и используют
classloader плагина-цели (`getPlugin("...").getClass().getClassLoader()`), поэтому
работают и при изолированных classloader'ах Paper. Ошибки вызовов пишутся в лог
на уровне `FINE`; один сбой не ломает скрипт.

Все скрипты DarkScript исполняются в основном потоке (тик-планировщик
`ScriptScheduler`), поэтому вызовы Bukkit/ModelEngine/MythicMobs из builtins
безопасны.

## PlaceholderAPI

- Подключается при наличии включённого PlaceholderAPI; запоминает метод
  `PlaceholderAPI.setPlaceholders(OfflinePlayer, String)`.
- Плейсхолдеры `%...%` разворачиваются для игрока в `display-name` и `lore`
  предмета, в строковых `placeholders` предмета/способности, в тексте
  `say`/`actionbar`/`tell`/`broadcast`/`title` и явно через `papi(text)`.
- Подробнее — [syntax.md](syntax.md#placeholderapi).

## ModelEngine

Проверено на **ModelEngine R4.1.1** (Purpur/Paper 26.3, `v26_3` NMS).
Хук повторяет публичный API ModelEngine:

- `ModelEngineAPI.getBlueprint(id)` — проверка, что blueprint импортирован;
- `ModelEngineAPI.getOrCreateModeledEntity(Entity)` — получить/создать
  `ModeledEntity` для сущности;
- `ModelEngineAPI.createActiveModel(id)` — создать `ActiveModel`;
- `ModeledEntity.addModel(activeModel, true)` / `removeModel(name)` /
  `getModels()` / `setBaseEntityVisible(boolean)` / `isDestroyed()`;
- `ActiveModel.setScale(double)` / `getAnimationHandler()` / `destroy()`;
- `AnimationHandler.playAnimation(name, lerpIn, lerpOut, speed, force)` /
  `stopAnimation(name)` / `forceStopAnimation(name)` / `forceStopAllAnimations()`.

ID модели — это имя файла blueprint в нижнем регистре (как в
`plugins/ModelEngine/blueprints/*.bbmodel`), например `frost_giant`. Хук
нормализует id к нижнему регистру и ищет модель в `ModeledEntity.getModels()`
без учёта регистра.

| Builtin | Результат | Описание |
|---|---|---|
| `model_spawn(entity, model_id [, scale [, hide_base]])` | bool | Прикрепить модель к сущности. `scale` по умолчанию `1.0` (значения `<= 0` игнорируются); `hide_base` по умолчанию `true` — ванильная сущность скрывается от других игроков (`setBaseEntityVisible(false)`). Повторный вызов с тем же id заменяет прежнюю модель (она уничтожается). Если blueprint ещё не импортирован или событие `AddModelEvent` отменено — `false`. |
| `model_remove(entity [, model_id])` | bool | Убрать модель с сущности. Без `model_id` (или `"*"`) снимаются все модели. Когда моделей не остаётся, базовая сущность снова становится видимой, а `ModeledEntity` снимается с учёта (`ModelEngineAPI.removeModeledEntity`). |
| `model_animate(entity, model_id, animation [, speed [, lerp_in [, lerp_out [, force]]]])` | bool | Запустить анимацию blueprint'а. `speed` = `1.0`, `lerp_in`/`lerp_out` = `0` **тиков** (делятся на 20 перед передачей в ModelEngine, который принимает секунды), `force` = `true`. Имя анимации приводится к нижнему регистру. Неизвестная анимация → `false` (ModelEngine возвращает `null`). |
| `model_stop(entity, model_id [, animation [, immediate]])` | bool | Остановить анимацию. Без `animation` (или `"*"`) — `forceStopAllAnimations()`. `immediate` = `false` — плавное затухание (`stopAnimation`), `true` — мгновенно (`forceStopAnimation`). Если указанная анимация сейчас не проигрывается, возвращает `false`. |
| `model_exists(entity [, model_id])` | bool | С `model_id` — прикреплена ли эта модель к сущности; без него — есть ли у сущности хотя бы одна модель ModelEngine. |

Особенности:

- Модели рендерит сам ModelEngine фейковыми `ItemDisplay`-сущностями; DarkSnow
  только вызывает его API, не вмешиваясь в пакеты и не создавая свои модели.
- Если установлен MythicMobs, ModelEngine импортирует blueprint'ы после
  `MythicCompatibility.tryApply` (включая модели из Mythic-паков). До окончания
  импорта `model_spawn` вернёт `false`; после `/meg reload` или события
  `ModelRegistrationEvent(FINISHED)` модели доступны.
- При установленном MythicMobs его собственная механика `model{...}` может
  сама прикреплять модели ModelEngine к мифическим мобам. Не смешивайте её с
  `model_spawn` на том же мобе для одного и того же blueprint — `addModel`
  заменит существующую модель.
- Скрытие базы (`hide_base = true`) рассчитано на мобов/NPC. Для игрока
  передавайте `hide_base = false`, если не нужен полный disguise-эффект.
- При смерти/выгрузке сущности ModelEngine сам очищает модель; хук не хранит
  ссылок на `ModeledEntity`/`ActiveModel` между вызовами.

Пример:

```dark
on item_right_click:
    let target = ray_target(5.0)
    if target != null and model_exists(target, "frost_giant"):
        model_animate(target, "frost_giant", "attack", 1.5, 2, 4, true)
    elif target != null:
        say "Модель frost_giant не найдена"
```

## MythicMobs

Проверено на **MythicMobs 5.14.0**. Хук получает
`MythicBukkit.inst().getAPIHelper()` и вызывает:

- `BukkitAPIHelper.spawnMythicMob(type, location[, level])`;
- `BukkitAPIHelper.castSkill(entity, skill)`;
- `BukkitAPIHelper.isMythicMob(entity)`;
- `BukkitAPIHelper.getMythicMobInstance(entity)` → `ActiveMob`;
- `ActiveMob.getMobType()` / `getLevel()` / `despawn()`.

| Builtin | Результат | Описание |
|---|---|---|
| `mythic_spawn(type, location [, level])` | entity \| null | Заспавнить мифического моба по внутреннему имени типа. `level` — целое число (если не указано, используется уровень по умолчанию). Неизвестный тип/ошибка → `null`. |
| `mythic_skill(entity, skill)` | bool | Применить MythicMobs-скилл к сущности (`castSkill`). |
| `mythic_is_mob(entity)` | bool | Является ли сущность мифическим мобом. |
| `mythic_mob_type(entity)` | string | Внутреннее имя типа (`getMobType()`), иначе `""`. |
| `mythic_level(entity)` | double | Уровень мифического моба, иначе `0`. |
| `mythic_despawn(entity)` | bool | Убрать моба через MythicMobs (`ActiveMob.despawn()`); для немагической сущности `false`. |

Пример совместного использования с ModelEngine:

```dark
# Спавн босса, привязка модели ModelEngine и каст скилла
let boss = mythic_spawn("FrostGiant", player.location, 10)
if boss != null:
    say "Босс: ${mythic_mob_type(boss)} ур. ${mythic_level(boss)}"
    model_spawn(boss, "frost_giant", 1.2)
    mythic_skill(boss, "frost_nova")
```

- Типы мобов и скиллы задаются в конфигурации MythicMobs
  (`plugins/MythicMobs/Mobs/`, `Skills/`); DarkSnow их не создаёт.
- Смерть/деспавн моба MythicMobs сам обрабатывает; `mythic_despawn` нужен для
  принудительного удаления из скрипта.
- `mythic_spawn` возвращает обычную Bukkit-сущность, поэтому с ней работают
  остальные builtins (`teleport`, `damage`, `potion`, `entity_state_set`,
  `model_spawn`, ...).

## Проверка

Регрессионный скрипт `tests/scripts/engine_hooks.ds` проверяет, что при
отсутствующих плагинах и при отсутствующих blueprint'/мобе все builtins
безопасно возвращают нейтральные значения (`false`, `""`, `0`, `null`).
Запуск: `/ds run engine_hooks` (см. [tests/README.md](../tests/README.md)).
Активные ветки (спавн `SkeletonKing` с уровнем, `mythic_skill`, привязка и
снятие `internal_fire`) проверены вручную на стенде с ModelEngine R4.1.1 и
MythicMobs 5.14.0 (22.12.2026).
