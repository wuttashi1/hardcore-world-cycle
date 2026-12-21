![Hardcore World Cycle • WUTSHY](cover.svg)

**Русский** · [English](README.en.md)

# Hardcore World Cycle

**Minecraft 26.2 · Fabric · Java 25** — у команды общий запас жизней. После последней смерти сервер архивирует прохождение и открывает новый мир. Два ритуала с тотемами разделяют приглашение на сервер и допуск к хардкору.

[Скачать 0.4.1-dev](https://github.com/wuttashi1/hardcore-world-cycle/releases/download/v0.4.1-dev/hardcore-world-cycle-0.4.1-dev.jar) · [SHA-256](SHA256SUMS.txt) · [Команды](docs/COMMANDS.md) · [Discord](docs/DISCORD.md)

> Сборка для тестового сервера. Перед установкой сделайте внешнюю резервную копию. Автоматические тесты прошли. Полный цикл с игроками требует [проверки](docs/MANUAL-ACCEPTANCE.md).

В 0.4.1 добавлено обновление приветственной карточки Discord. Адрес, ID и ссылка в примерах условные. Укажите свои значения перед включением моста.

Механика вдохновлена [Server Reset On Any Player Death](https://github.com/adotishere/ServerResetOnAnyPlayerDeath). Реализация самостоятельная. Не устанавливайте два мода сброса одновременно.

## Как устроен цикл

Корневые `minecraft:overworld`, `the_nether`, `the_end` остаются внутренней основой сервера. Игроки играют в отдельной тройке:

- `hardcore-world-cycle:run_<id>_overworld`
- `hardcore-world-cycle:run_<id>_nether`
- `hardcore-world-cycle:run_<id>_end`

У каждого прохождения есть номер, UUID и seed. UUID не переиспользуется даже при restore. Порталы связывают измерения текущего прохождения. При входе игрок направляется в активный run.

При финальной смерти: перехват `ServerPlayer.die` после vanilla-проверки тотема → cinematic → сохранение и flush → копирование и ZIP на отдельном IO-потоке → SHA-256 проверка каждого файла → transition → закрытие старой тройки → создание новой → перенос игроков → запись commit → очистка закрытых старых измерений и rotation. В reset-коде нет остановки процесса сервера или намеренного отключения игроков.

Ошибка backup останавливает переход до закрытия исходного мира. Ошибка записи чанков Minecraft также блокирует reset. Оператор получает сообщение и stack trace в журнале.

## Установка и обновление

1. Использовать отдельный тестовый Fabric dedicated server **26.2**, JDK 25.
2. Установить Fabric Loader 0.20.1 или совместимый новее, Fabric API для 26.2.
3. Остановить сервер для установки JAR. Убрать предыдущий JAR HWC, оставить только `hardcore-world-cycle-0.4.1-dev.jar`.
4. Не устанавливать одновременно Server Reset On Any Player Death или другой мод управления reset/dimensions.
5. Запустить сервер самостоятельно. Мод создаст конфигурацию и активную тройку измерений.

При первом переходе со старого прототипа начинается новое прохождение. Старые корневые чанки не удаляются. Исходные playerdata/stats/advancements сохраняются в `config/hardcore-world-cycle/original-player-data/` перед изменением данных игроков. Это архив миграции, не обычный ZIP-backup для `/hwc restore`.

## Сборка

Установите JDK 25. Для компиляции положите [Discord Integration](https://github.com/ErdbeerbaerLP/DiscordIntegration) в `libs/dcintegration-fabric-MC26.2-3.2.0.jar` и выполните `./gradlew build` или `gradlew.bat build`. При запуске сервера Discord Integration нужен только для моста. Результат сборки появится в `build/libs`.

Версии: Minecraft 26.2, Loom 1.17.21, Gradle 9.5.1, Loader 0.20.1, API 0.161.0+26.2. Mappings не нужны: актуальный необфусцированный workflow. Только один target, без Stonecutter и multi-version build.

## Конфигурация

`config/hardcore-world-cycle/config.json`:

```json
{
  "deathLimit": 1,
  "tracking": "ALL",
  "players": [],
  "maxBackups": 3,
  "debug": false,
  "development": { "fastCinematic": false },
  "cinematic": { "enabled": true, "durationSeconds": 18, "skipPercentage": 60 },
  "newWorld": { "resetPlayerData": true, "resetAdvancements": true, "resetStatistics": true },
  "ignoreOperators": false,
  "motd": {
    "enabled": true,
    "line1": "§cHardcore §8• §fWorld #{world}",
    "line2": "§7Deaths: {deaths}/{death_limit}"
  }
}
```

`players` содержит UUID. Режимы `ALL`, `INCLUDE_ONLY`, `EXCLUDE`. Creative/spectator смерти не учитываются. При не-финальной смерти игрок автоматически возвращается к respawn point; `keepInventory` учитывается. По умолчанию новый run очищает inventory, ender chest, XP, recipes, advancements, statistics и respawn point. Restore импортирует сохранённые данные независимо от настроек сохранения между новыми runs.

Неверная конфигурация при старте даёт предупреждение и безопасные defaults на текущую сессию; исходный файл сохраняется. Неверный `/hwc reload` отклоняется без изменения рабочей конфигурации. Backup обязателен, `maxBackups >= 1`: отключение защиты от неудачного backup не предусмотрено.

MOTD поддерживает `{world}`, `{deaths}`, `{death_limit}`, `{players}`, `{max_players}`, `{status}` и коды `§`. Также распознаются простые `<red>`, `<gray>`, `<dark_gray>`, `<white>`, `<reset>`; это не полный MiniMessage parser. Во время перехода вторая строка показывает фазу.

## Команды

Все команды требуют OP level 4. Alias: `/hardcoreworldcycle`.

| Команда | Назначение |
| --- | --- |
| `/hwc status` | Номер мира, фаза, смерти, фильтр, backups, ошибка |
| `/hwc reset` → `/hwc reset confirm` | Reset с подтверждением на 30 секунд |
| `/hwc reset now` | Reset без cinematic, с обязательным backup |
| `/hwc skip` | Немедленно завершить cinematic |
| `/hwc backup list` | Доступные archives и время UTC |
| `/hwc backup create` | Backup без смены мира и без расходования номера |
| `/hwc backup delete <world>` | Удалить последний backup выбранного неактивного номера |
| `/hwc restore <world>` → `/hwc restore <world> confirm` | Проверить backup, сделать safety backup текущего run, восстановить выбранный |
| `/hwc deaths`, `deaths set <n>`, `deaths reset` | Управление счётчиком; значение ниже deathLimit |
| `/hwc config deathLimit <n>` | Лимит смертей |
| `/hwc config backupCount <n>` | Число хранимых ZIP-архивов |
| `/hwc config cinematic <true/false>` | Включение cinematic |
| `/hwc config cinematicDuration <0..120>` | Длительность в секундах |
| `/hwc config skipPercentage <1..100>` | Процент голосов |
| `/hwc players mode all/include/exclude` | Режим фильтра |
| `/hwc players list`, `players add/remove <name-or-UUID>` | UUID-список; имя только онлайн-игрока |
| `/hwc history` | Последние 20 записей истории |
| `/hwc reload` | Перечитать конфигурацию |
| `/hwc recover` | Вернуться к исходному run после FAILED; не запускает новый reset |
| `/hwc debug` | Текущие debug-настройки |

При `debug: true`: `/hwc test death` запускает финальную смерть независимо от UUID-фильтра, `/hwc test reset` — полный цикл без cinematic, `/hwc test cinematic` — только preview, `/hwc test backup` — backup, `/hwc test transition` и `/hwc test return` — переход/возврат. Тестовые death/reset действительно меняют прохождение.

`development.fastCinematic: true` сокращает cinematic до 3 секунд. По умолчанию выключено.

## Cinematic и vanilla protocol

Реализованы titles, bossbar, гром, частицы и визуальные взрывы без разрушения блоков. Игроки остаются живыми, входящие игровые действия и урон блокируются. Это простая cinematic; движущейся камеры и имитации разрушения чанков пока нет.

F работает как **Press F to vote skip**. Сервер получает swap-hand action, а не непрерывное состояние клавиши или key-up. Во время cinematic предметы не меняются местами. Голоса уникальны по UUID, выход удаляет голос. Нужно `ceil(online * percentage / 100)` голосов; при 4 игроках и 60% — 3. OP `/hwc skip` имеет приоритет.

## Файлы, backup и recovery

- `cycle.json` — авторитетный атомарный журнал: active/target UUID, seed, phase, deaths, следующий номер.
- `state.json` — совместимая сводка для прежнего прототипа; не редактировать её для управления новым циклом.
- `players/` — принадлежность playerdata к run, чтобы офлайн-игрок не переносил прогресс из старого мира.
- `history/` — история, независимая от rotation.
- `transactions/` — временные снимки для rollback.
- `run-baselines/` — данные восстановленного run для последующего входа офлайн-игроков.
- `backups/hardcore-world-cycle/world-<number>-<time>-<uuid>.zip` — архивы вне world directory.

Архив содержит три игровых измерения, соответствующие playerdata/stats/advancements, level.dat, datapacks, server data, metadata и SHA-256 manifest. Публикация через проверенный временный файл и atomic rename. Restore проверяет manifest, версию Minecraft и наличие всех трёх измерений; файлы извлекаются в новую папку, без записи поверх активного мира.

При crash до commit сохраняется исходная тройка; при следующем старте journal выбирает её и возвращает сохранённые данные игроков. После commit выбирается новая тройка. Старые игровые папки очищаются только после закрытия и commit. Не удалять `cycle.json`, `transactions` или `run-baselines` вручную во время восстановления. Ошибки cleanup оставляют файлы, а не уничтожают рабочий run.

## Ограничения и ручная приёмка

- Эта сборка не проверена запуском Minecraft: подключение vanilla-клиента, применение Mixins, HUD, порталы, отсутствие disconnect и полный crash/restart сценарий требуют ручной проверки.
- Root world и его серверные глобальные хранилища остаются общими. Restore не перезагружает datapack registry, scoreboard, custom global SavedData других модов и функции сторонних модов. Данные включаются в архив для отдельного восстановления; runtime restore здесь восстанавливает run dimensions, player progression и стандартное время/погоду. Это не полный restore произвольной modpack-среды.
- Копирование/ZIP/проверка большого snapshot и подготовка файлов restore выполняются на IO-потоке. Minecraft save/flush/close, создание измерений, подготовка spawn и загрузка данных онлайн-игрока остаются на server thread. На большом мире они могут дать паузу; performance-приёмка не выполнена.
- Входящие игроки ждут окончания reset на этапе подготовки spawn. Очень долгий backup может превысить сетевой timeout. Уже подключённые игроки не отключаются кодом HWC намеренно.
- Во время snapshot не использовать сторонние инструменты изменения мира, vanilla административные команды или моды, самостоятельно пишущие world/player files. Защита охватывает обычные vanilla tick/save paths, а не произвольный внешний IO.
- Restore не восстанавливает связи с осёдланными entities и летящими ender pearls. Артефакты незавершённых транзакций могут оставаться на диске для восстановления.
- Сборка пока не выполняет весь production Definition of Done. До реального применения нужны ручные сценарии из `docs/MANUAL-ACCEPTANCE.md`.

## Обновление 0.3.0-dev

Добавлены постоянный допуск к хардкору, защищённые новички в Adventure и допуск через ПКМ тотемом по новичку. Перед первым использованием OP выдаёт себе `/hwc admission verify <имя>`. Автоматической верификации старых игроков нет. Полный актуальный список команд и ограничения: [docs/COMMANDS.md](docs/COMMANDS.md).

Для vanilla-сердец hardcore нужен новый вход после обновления серверного JAR. Сборку проверять с клиентом: проверка запуска сервера без игроков не подтверждает HUD, freeze и передачу тотема.

### 0.3.1: приглашения через спасение тотемом
Игрок из стандартного whitelist может назвать тотем точным ником и активировать его смертельным уроном. После проверки профиля ник добавляется в whitelist, а общий чат получает случайное объявление. Хардкор-допуск не выдаётся: новичок остаётся защищённым гостем и нуждается во втором тотеме от верифицированного игрока. Инструкции, команды и ограничения: [docs/COMMANDS.md](docs/COMMANDS.md).

### 0.4.0: Discord
Опциональный мост к Discord Integration Fabric 3.2.0: уведомления о тотемах/смертях/смене миров, редактируемая карточка общих жизней и участников, номер мира и жизни в описании канала. Использует существующее подключение бота и чат Discord Integration. [Настройка и ограничения](docs/DISCORD.md).

---

[WUTSHY · IT Portfolio](https://wutshy.vercel.app/connect#hardcore-world-cycle) · [GitHub](https://github.com/wuttashi1)
