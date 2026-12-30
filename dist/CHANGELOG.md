# Changelog

## 1.2.0 — подготовка к глобальному релизу

- Кастомные блоки в стиле Oraxen (`blocks/*.yml`): note_block-реализация,
  id в PDC чанка, авто-состояния (до 400), защита от физики/поршней/взрывов/огня,
  дроп и действия по ПКМ; builtins `set_custom_block`/`custom_block_id`.
- Мебель (`furniture/*.yml`): ItemDisplay + Interaction, хитбокс, сидение
  (`sit`/`seat-height`), GUI и действия по ПКМ, удаление Shift+ПКМ/ударом.
- Глифы (`glyphs/*.yml`): токены `:id:` в предметах, блоках, мебели, GUI,
  языках и скриптах; авто-символы private-use; builtin `glyph()`.
- GUI (`guis/*.yml`): Bukkit-инвентари с fill, диапазонами слотов и действиями
  Oraxen-стиля (`[give]`, `[open]`, `[sound]`, `[console]`, ...); команда
  `/ds open`, builtins `open_gui`/`close_gui`.
- Удалён клиентский мост DarkSnowClient и API каналов; логика `ShaderEffects`
  оставлена закомментированной, экранные шейдеры и команды `/ds shader(s)`
  отключены.
- Удалены механика костров/катсцены, таланты и интеграция VRX Clans вместе с
  builtins, командами, рецептами событий и настройкой `client`.
- Мировой Iris-шейдерпак перенесён в `config.yml` (`shaders.*`) и встраивается
  в `resourcepack.zip`; при `shaders.enabled: false` шейдеры (включая
  `pack/shaders/`) не попадают в пак.
- Добавлена асинхронная проверка лицензии/сети: altteam.ru → fallback google.com,
  статус пишется в лог (`license-check.*`).
- Чистая структура `plugins/DarkSnow/`: автомиграция `config.yml`, перенос
  `global_state.yml` в `cache/`, удаление устаревших файлов и папок, вывод пака
  в `resourcepack.zip`.
- DarkScript/Denizen YAML: добавлены Denizen-команды `assign`, `teleport`,
  `rotate`, `face`, `launch`, `shoot`, `spawn`, `strike`, `pull`, `inventory`,
  модификаторы тегов/переменных (`dn_modify`), улучшены теги и процедуры.
- Denizen YAML: `random`-блок, `foreach ... index:<var>`, флаги `:+N`/`:-N`/`remove`,
  теги `server.current_tick`, `server.online_players_count`, `world.entities`,
  `world.spawn_location`, `world.sea_level`, `player.inventory_size`,
  `player.location.block_type/chunk_x/sea_level`, модификаторы `.as_location`,
  `.as_entity`, `.as_player`.
- Производительность: индекс глобальных событий (быстрая диспетчеризация без
  перебора всех скриптов), кэш путей тегов, ускоренный поиск переменных.
- Предметы и рецепты: глайнт, редкость, стопка, еда, цвет кожи, skull, trim,
  кастомные данные, все основные типы рецептов (см. `docs/yaml-schema.md`).
- Документация и `dist/` приведены в соответствие с текущим кодом.
- `tests/scripts/engine_denizen3.yml`: проверка `assign`, тегов, модификаторов,
  `rotate`/`teleport`.

## 1.2.0 — костры, катсцена, UI талантов и Denizen YAML

### Костры и катсцена

- Новый модуль `campfire`: регистрация костров (`campfires.yml`), личные открытия
  (`campfires/players/<uuid>.txt`), шаринг с соклановцами, перемещение, отдых,
  кулдауны и бой-блокировка.
- ПКМ по костру в радиусе 2 блоков: посадка в 2 блоках лицом к центру и катсцена —
  камера облетает костёр (5.5 блока по горизонтали, 3 по вертикали, 60 с/круг).
- Команды `/ds campfire ...`, право `darksnow.command.campfire`, builtins `campfire_*`.
- Канал `darksnow:campfire` (опкоды 140–145), `ClientSettings.channelCampfire`.

### Кланы

- Выбран VRX Clans (1.0.8), мягкий хук через рефлексию (`VrxClansHook`),
  `softdepend: [ VRXClans ]`; без плагина костры работают как личные.

### Клиентский мост DarkSnowClient и API

- Серверная часть клиентского моста вынесена из `core` в отдельный плагин
  **DarkSnowClient** (`client-plugin/`, `depend: [ DarkSnow ]`): `ClientBridge`,
  `DsProtocol`, `ClientSettings`, `CombatRollService`, `AttackAnimationService`,
  `AetherShieldService`.
- Публичный `api/`: `DarkSnowApi` (`talents()`, `campfires()`, `screenEffects()`,
  `registerClientLink(...)`), `TalentsApi`, `CampfiresApi`, `ScreenEffectsApi`,
  семантический `ClientLink` (по умолчанию `NOOP`). `Main` регистрирует API в
  `ServicesManager`, `DarkSnowCore` вызывает только `ClientLink`.
- Каналы, протокол v2, `combat-roll`, `combat-animations` и `security`
  перенесены в `plugins/DarkSnowClient/config.yml`; AetherShield пишет отчёты в
  `plugins/DarkSnowClient/security.log`. В `plugins/DarkSnow/config.yml` осталась
  только `client.talents.starting-points`.
- В ядре остались `ShaderEffects` и `ShaderPackService` (`core/client`), которые
  работают через `ClientLink` и fallback на частицы/звук.

### Хуки ModelEngine и MythicMobs

- Мягкие рефлексивные хуки `ModelEngineHook` (проверено на R4.1.1) и
  `MythicMobsHook` (проверено на 5.14.0) с загрузкой классов через classloader
  целевого плагина; `softdepend: [ PlaceholderAPI, VRXClans, ModelEngine, MythicMobs ]`.
- Builtins ModelEngine: `model_spawn(entity, model_id [, scale, hide_base])`,
  `model_remove(entity [, model_id])`,
  `model_animate(entity, model_id, animation [, speed, lerp_in, lerp_out, force])`,
  `model_stop(entity, model_id [, animation, immediate])`,
  `model_exists(entity [, model_id])`; лерп задаётся в тиках и переводится в секунды.
- Builtins MythicMobs: `mythic_spawn(type, location [, level])`,
  `mythic_skill(entity, skill)`, `mythic_is_mob(entity)`, `mythic_mob_type(entity)`,
  `mythic_level(entity)`, `mythic_despawn(entity)`.
- Без установленных плагинов/blueprint'ов/мобов builtins возвращают нейтральные
  значения (`false`, `""`, `0`, `null`); регрессия — `tests/scripts/engine_hooks.ds`,
  активные ветки проверены на стенде с `SkeletonKing` и `internal_fire`.
- Документация: `docs/hooks.md`, обновлены `docs/syntax.md`, `docs/project-map.md`.

### Клиент DarkNautilus

- `CampfireScreen` поверх размытой катсцены: Таланты / Перемещение / Отдых / Встать.
- `TalentScreen`: сетка талантов с ветвями и связями, панорама/зум/центр (`R`),
  выбор, 2×ЛКМ — изучить, карточка узла и статистика, сброс древа.
- `CampfireCamera` + `CameraOrbitMixin` (орбита камеры), `OptionsBlurMixin`
  (блюр 33% на экранах костра/талантов), `ClientConfig.campfire.blurPercent`.
- `TalentClientState` разбирает JSON в модели, `CampfireClientState` — сессия и список.

### Таланты

- Подписи ветвей `clusters` в YAML/JSON, пример `talents/pvp.yml` (25 узлов,
  Натиск / Стойкость / Живучесть), `TalentTree`/`TalentLoader`/`TalentManager`.

### Скрипты

- Нативный Denizen YAML-движок в `core/script/denizen`: компиляция `scripts/**/*.yml`
  в AST DarkScript, теги, команды, глобальные события `DenizenEventBridge`,
  `run_script` builtin, пример `scripts/example_denizen.yml`.
- `RESOURCE_VERSION = 6` (добавлены `talents/pvp.yml`, `scripts/example_denizen.yml`).

### Аудит и доработка движка (регрессия на стенде Purpur 26.3)

- **DarkScript**: функции возвращают значения (`return <expr>`, `let v = call f(...)`,
  `set v = call f(...)`, `v = call f(...)`), значение доходит из циклов и после `wait`;
  `break`/`continue` не пересекают границы функций и вложенных скриптов; составные
  присваивания `+= -= *= /= %=`; `not` связывается слабее сравнений; bare-вызов
  `f(...)` в позиции инструкции; `run_script(name, args...)` / `run_script(name, [args])` /
  `run_script(player, name, ...)` с возвратом `true/false`; `has_permission(player, node)`;
  `len` для массивов; `join` с пустым списком; понятная ошибка `give_item` для неизвестного
  id; безопасное чтение свойств `Location` без мира; стековые области видимости,
  игрока и аргументов в `ScriptContext`.
- **Denizen YAML**: вложенный `run <script> [args...] def:name:value as:<player> determine:<var>`
  в том же `Execution` (с `wait` и возвратом значения), `determine`/`return <expr>`;
  `break`/`continue`; `flag player|target|server` (запись, чтение в переменную, `++`/`--`);
  `define` с выражениями; теги `<server.flag[...]>`, значения по умолчанию
  `<player.flag[key]=default>`, `<player.has_permission[...]>`, `<player.item_in_hand>`,
  `<args>`/`<arg1>` (каждый аргумент отдельно), `<entity>`/`<damage>` → `event.*`,
  `context.` без учёта регистра; прямые вызовы всех builtins; `wait`/`wait(...)`/`wait N`;
  новые алиасы событий (`player swaps hands`, `player dies`, ...), определение атакующего
  по снаряду, защита `ScriptDamage` от рекурсии на уроне/смерти/блоках.
- **Реестр скриптов**: поиск регистронезависим, расширение можно опускать, ведущий `./`
  отбрасывается, дубли имён логируются с предупреждением.
- **Тесты**: регрессионные скрипты движка вынесены в `tests/scripts/` с
  инструкцией и ожидаемыми строками в `tests/README.md`; проверены на стенде Purpur 26.3.
- **Документация**: `docs/project-map.md` (карта проекта), обновлены `docs/denizen.md`,
  `docs/syntax.md`, README; `dist/DarkSnow-1.2.0.zip` пересобран с новым jar.

### Документация и релиз

- `docs/campfires.md`, `docs/denizen.md`, `docs/hooks.md`, `docs/project-map.md`,
  обновлены `channels.md`, `talents.md`, `syntax.md`, `yaml-schema.md`,
  `migration.md`, README и `dist/INSTALL.txt`.
- Версия 1.2.0, пересобран `dist/DarkSnow-1.2.0.zip` (в комплекте
  `DarkSnow-1.2.0.jar` и `DarkSnowClient-1.2.0.jar`).

## 1.1.0 — клиентский мост и таланты

- `DarkNautilus-Paper` объединён с DarkSnow: handshake, меню, серверный кувырок,
  анимации удара, AetherShield, экранные шейдеры.
- Каналы протокола v2: `darksnow:main`, `darksnow:combat`, `darksnow:talent`,
  `darksnow:effects`; настраиваются в `config.yml` (`client.channels`).
- Система талантов: `talents/*.yml`, очки/ранги в PDC, предусловия, команды
  `/ds talent`, builtins `talent_*`, JSON-снимки в `darksnow:talent`.
- Клиент: мультиканальные payload-типы, `TalentClientState`, запросы списка/дерева/
  разблокировки/сброса, канал шейдеров `darksnow:effects`.
- Документация: `docs/channels.md`, `docs/talents.md`.

## 1.0.0 — первый релиз

### Предметы и ресурспак

- YAML-предметы: материал, MiniMessage-имя, lore, модели, CustomModelData,
  зачарования, флаги, атрибуты, броня и equipment-модели.
- Генерация ресурспака: `item_model`, `equipment`, zip + SHA-1, self-host/external,
  отправка игрокам, атомарная подмена, фоновое обновление.
- Immutable-реестр предметов, клонирование прототипов при выдаче.
- `/ds give`, `/ds reload`, `/ds pack`.

### DarkScript

- Лексер/парсер/ AST, интерпретатор с frame stack.
- `wait` без отдельного Bukkit-таска на каждый вызов.
- Функции, события, циклы, условия, `${...}`-интерполяция.
- Песочница: белый список builtins, лимит шагов, таймаут.
- Кэш скомпилированных AST по mtime/размеру.
- Более 100 builtins: сущности, блоки, инвентарь, здоровье, эффекты, состояние,
  математика, строки, списки, PAPI.
- `/ds run`, `/ds bench`.

### Способности

- `abilities` в `items/*.yml`: trigger, function, cooldown, cooldown-group,
  require-target, condition, placeholders.
- Триггеры кликов, ударов, получения урона, убийства, смены руки, sneak/jump/consume,
  damage/break предмета, block break/place, death/respawn, projectile hit.
- `event.*` и `ability.*` в скриптах.
- PlaceholderAPI в имени/lore, placeholders, текстах и условиях.

### Визуал

- Партиклы, `ring`, `wave` (ease-out), `beam`, `helix`, `sphere`, звуки.
- Экранные шейдерные эффекты через клиент DarkNautilus:
  `shader`, `shader_stop`, `shader_clear`, `shake`, `flash`, `tint`,
  14 пресетов, fade in/out, fallback на партиклы.
- Генерация Iris-шейдерпака `/ds shaders build`: тени 12 чанков, облака,
  god rays, холодная цветокоррекция (MIT-шаблон Glimmer).

### Тестовый предмет

- «Ледяная Скорбь» (`awakened_lichblade`): 7 способностей, души до 10,
  лимиты источника (1/2/9999), ульта, шейдерные эффекты.

### Производительность

- Бенчмарк `/ds bench`: реалистичная способность ~0.02 мс/вызов,
  100 независимых выполнений ~0.8 мс.
- Быстрый путь вызова builtins без двойного поиска.
- Переиспользование массивов cos/sin в волнах.
- Планировщик без обёрток на каждый `wait`.

### Документация

- `docs/syntax.md`, `docs/yaml-schema.md`, `docs/shader-effects.md`,
  `docs/migration.md`, README.

### Клиентский мост и таланты

- `DarkNautilus-Paper` объединён с DarkSnow: handshake, меню, кувырок, анимации удара,
  AetherShield, шейдеры.
- Каналы: `darksnow:main`, `darksnow:combat`, `darksnow:talent`, `darksnow:effects`.
- Система талантов: `talents/*.yml`, очки и ранги в PDC, предусловия, `/ds talent`,
  builtins `talent_*`, JSON-снимки в `darksnow:talent`.
- Клиентский мод: мультиканальные payload-типы, `TalentClientState`, запросы
  списка/дерева/разблокировки/сброса.

### Отложено

- Denizen-мост (этап 5) — опциональный модуль, на сервере Denizen не используется.
- Настоящие raymarched volumetric clouds для Iris-пака.
- Блочные предметы.