# Мировые шейдеры DarkSnow

## Как это устроено

DarkSnow не использует клиентский мод и не отправляет экранные шейдерные пакеты.
Мировой Iris-шейдерпак на основе MIT-шаблона **Glimmer** (jbritain) встраивается
непосредственно в `resourcepack.zip` при сборке ресурспака. Игроку достаточно
включить собранный ресурспак и Iris-совместимый шейдер `DarkSnow Shaders`.

Вся настройка находится в `plugin/src/main/resources/config.yml` в секции `shaders`.

## Настройки `config.yml`

```yaml
shaders:
  enabled: true
  shadows: true
  clouds: true
  shadow-distance-chunks: 12     # 12 = 192 блока
  shadow-map-resolution: 1024    # 512/1024 low, 2048/4096 качественнее
  shadow-samples: 4
  saturation: 0.7
  contrast: 1.05
  exposure: 35
  godrays: 1
  tint: "#d1e6ff"
  tint-amount: 0.35
  tint-lift: "#02040a"
```

- `enabled: true` — файлы шаблона шейдеров копируются в `shaders/` внутри
  `resourcepack.zip` (и патчатся значениями ниже).
- `enabled: false` — шейдеры не встраиваются вообще, включая пользовательские
  файлы из `pack/shaders/`; ресурспак собирается без каталога `shaders/`.

Переопределить файлы шаблона можно, положив свои в `plugins/DarkSnow/pack/shaders/` —
они имеют приоритет над шаблоном и копируются только при `shaders.enabled: true`.

## Сборка и обновление

1. Настройте секцию `shaders` в `config.yml`.
2. Выполните `/ds pack` или `/ds reload` — будет собран
   `plugins/DarkSnow/resourcepack.zip` (путь меняется полем
   `resource-pack.generation.output`).
3. Раздайте пак игрокам (self-host/external или вручную).
4. В Iris выберите шейдер **DarkSnow Shaders**.

## Происхождение

Пак собран из шаблона **Glimmer** (MIT), внутри zip сохраняются `LICENSE` и
`NOTICE.txt`. Это не копия Complementary: их лицензия запрещает перераспространение.
Шаблон даёт пониженную насыщенность, холодный тон в тенях, тени на 12 чанков,
процедурные облака и god rays.

## Удалённые экранные эффекты

Старый клиентский компаньон DarkNautilus и экранные пост-эффекты
(`shader()`, `shake()`, `flash()`, `tint()`) удалены из рабочей логики.
Исторический код `ShaderEffects.java` оставлен полностью закомментированным и не
регистрирует builtins и команды.
