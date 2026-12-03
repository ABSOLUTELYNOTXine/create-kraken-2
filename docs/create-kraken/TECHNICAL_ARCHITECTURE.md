# Create: Kraken — техническая архитектура и интеграция

Статус: документ фиксирует факты, найденные в исходниках на момент создания ветки, и отдельно отмечает проектные рекомендации. Это не утверждение, что вся предложенная архитектура уже реализована.

## 1. Общие цели архитектуры

Create: Kraken должен быть отдельным NeoForge-аддоном для Minecraft 1.21.1, использующим физическую среду Create Aeronautics.

Нельзя смешивать три ответственности:
1. игровая логика щупальца;
2. физическая симуляция щупальца;
3. отображение щупальца.

Они могут находиться в одном Gradle-модуле на ранней стадии, но должны оставаться логически раздельными.

## 2. Текущий корень Gradle-проекта

Внутренний корень проекта:

`Simulated-Project-main/Simulated-Project-main/`

В нём находятся:
- `settings.gradle.kts`;
- корневой `build.gradle`;
- корневой `gradle.properties`;
- `buildSrc/`;
- `simulated/common` и `simulated/neoforge`;
- `aeronautics/common` и `aeronautics/neoforge`;
- `offroad/common` и `offroad/neoforge`;
- `all-neoforge/`;
- `aeronautics-bundled/`;
- отдельные модули аддона `kraken/common` и `kraken/neoforge`.

Корневые `settings.gradle.kts` и `build.gradle` уже включают и конфигурируют Kraken по тому же multiloader-паттерну, который используется для остальных семейств.

### Принятое решение

Create: Kraken остаётся отдельным аддоном, а не частью `aeronautics-bundled`. Его самостоятельный NeoForge JAR собирается задачей:

`./gradlew :kraken:neoforge:build --no-daemon`

Это уже проверено на GitHub Actions: успешные результаты находятся в `docs/create-kraken/TEST_REPORT_001.md` и `docs/create-kraken/TEST_REPORT_003_SEGMENT_POSE.md`.

Исходники Aeronautics/Simulated остаются интеграционной базой. Не переносить регистрацию Kraken внутрь AeroEntityTypes и не менять базовые модули без необходимости.

## 3. Факты о версиях

Исходный корневой `gradle.properties` на базе ветки задаёт:
- `java_version=21`;
- `minecraft_version=1.21.1`;
- `neoforge_version=21.1.247`;
- `create_version=6.0.10-280`;
- `create_mod_version=6.0.10`;
- `sable_version=2.0.4-37`;
- `flywheel_version=1.0.6`;
- `ponder_version=1.0.81`.

Проверяй эти значения в ветке перед сборкой. Владелец обновляет исходный проект параллельно; новые значения в более свежем коммите могут быть правильнее исторического списка выше.

## 4. Как Aeronautics регистрирует сущности

Файл:
`aeronautics/common/src/main/java/dev/eriksonn/aeronautics/index/AeroEntityTypes.java`

На момент проверки Aeronautics использует Registrate и `EntityEntry`. Примеры:
- `PROPELLER_CONTROLLED_CONTRAPTION`;
- `GUST`.

Для этих типов указываются Entity factory, MobCategory, renderer/visual factory и параметры типа через builder.

Это пример стиля проекта, а не требование регистрировать щупальце в Aeronautics. Create: Kraken должен иметь собственную регистрацию в собственном namespace.

Файл:
`aeronautics/common/src/main/java/dev/eriksonn/aeronautics/Aeronautics.java`

В `Aeronautics.init()` вызываются инициализаторы блоков, block entities, items, entity types, sound events, registries и сетевых компонентов. Там же задаётся обработка общих событий.

Create: Kraken должен инициализировать собственные сущности через собственную точку входа и собственную регистрацию. Не добавляй регистрацию щупальца непосредственно в `AeroEntityTypes`, если нет отдельной причины, связанной с API или конкретной интеграцией.

## 5. Sable и физические SubLevel

Aeronautics использует Sable как физическую основу проекта.

В `Aeronautics.java` зарегистрирован callback:

`SableEventPlatform.INSTANCE.onPhysicsTick(AeronauticsCommonEvents::physicsTick)`

В `AeronauticsCommonEvents.physicsTick` доступны:
- `SubLevelPhysicsSystem`;
- `timeStep`;
- `ServerLevel`, получаемый через physics system.

Текущая реализация внутри этого callback вызывает `BalloonMap.physicsTick(level, timeStep)`. Это доказывает наличие точки расширения на physics tick, но не означает, что щупальце должно регистрироваться в коде Aeronautics или что callback автоматически даёт все нужные коллайдеры.

## 6. Изученные примеры Sable

### LaunchedPlungerEntity

Файл:
`simulated/common/src/main/java/dev/simulated_team/simulated/content/entities/launched_plunger/LaunchedPlungerEntity.java`

Это полезный пример сущности, которая взаимодействует с физическими SubLevel. В коде используются:
- `Sable.HELPER.getContaining(...)`;
- `ServerSubLevel`;
- `SubLevel`;
- `SubLevelPhysicsSystem`;
- `RigidBodyHandle`;
- `ForceTotal`;
- `PhysicsConstraintHandle`;
- преобразования координат через `logicalPose()`;
- применение импульсов в точках через physics handles;
- конфигурация ограничений между SubLevel.

В частности, пример показывает, что локальные координаты точки крепления нельзя бездумно считать мировыми. Положение переводится через `logicalPose`, а силы переводятся в подходящее пространство перед применением.

Этот код не является готовой реализацией щупальца. Не копируй схему plunger как есть: у щупальца будет длинная цепь из многих узлов, другой профиль движения и совершенно другая задача контакта.

### PropellerBearingContraptionEntity

Файл:
`aeronautics/common/src/main/java/dev/eriksonn/aeronautics/content/blocks/propeller/bearing/contraption/PropellerBearingContraptionEntity.java`

Показывает работу с Create controlled contraption entity и преобразование локального положения / вращения. Полезен при изучении того, как Aeronautics расширяет существующие объекты Create.

### LaunchedPlungerEntityRenderer

Файл:
`simulated/common/src/main/java/dev/simulated_team/simulated/content/entities/launched_plunger/LaunchedPlungerEntityRenderer.java`

В renderer есть пример построения визуальной верёвки по списку точек, Catmull-Rom-подобной интерполяции и обработки положений SubLevel при рендере. Это может быть полезным источником идей для отображения цепи щупальца.

Однако рендер верёвки не является физической симуляцией. В Create: Kraken визуальные точки должны формироваться из рассчитанного состояния, а не заменять его.

### CatmulRomSpline

Файл:
`simulated/common/src/main/java/dev/simulated_team/simulated/util/CatmulRomSpline.java`

В проекте имеется утилита для построения сглаженной кривой по набору контрольных точек. Она может быть полезна для промежуточной геометрии, но её нельзя автоматически принимать за основной solver или за решение столкновений.

## 7. Сущность щупальца

Предполагаемое имя сущности для первого прототипа: `tentacle`.

Предполагаемая команда вызова:

`/summon create_kraken:tentacle`

Ожидаемое поведение первой сущности:
- создаётся в точке summon;
- имеет устойчивую базовую точку;
- имеет собственный procedural controller;
- содержит собственное состояние цепи;
- непрерывно выполняет idle;
- отображает рассчитанную цепь;
- не ищет корабль и не атакует игрока.

Поскольку на первом этапе у сущности нет обычного перемещения по навигации Minecraft, базовый тип `Entity` с `MobCategory.MISC` выглядит более подходящим начальным вариантом, чем полноценный `Mob` с pathfinding goals. Но окончательно выбери тип после проверки требований регистрации, сериализации, синхронизации и тестирования summon. «Свой мозг» щупальца означает собственный контроллер поведения; это не обязательно должно быть наследование от vanilla Mob.

## 8. Предлагаемое разделение логики

Ниже логические роли, а не обязательные имена классов.

### TentacleEntity
- Minecraft Entity lifecycle;
- позиция основания и ориентация;
- сохранение постоянной идентичности экземпляра;
- синхронизация и взаимодействие с сервером;
- вызов контроллера в правильном игровом/физическом tick.

### TentacleBrain / TentacleController
- текущее поведенческое состояние;
- выбор режима idle или другого действия;
- параметры движения;
- будущие цели и реакции;
- решение, что должно происходить на текущем шаге.

### TentacleSimulation
- точки/узлы цепи;
- предыдущие позиции или скорости;
- ограничения длины;
- изгиб и сопротивление;
- влияние внешних сил;
- контактные ограничения;
- фиксированный шаг симуляции.

### TentacleRenderState
- интерполированные точки для текущего кадра;
- ориентация сегментов;
- параметры поверхности;
- неавторитетное визуальное сглаживание.

### TentacleRenderer / model adapter
- получает render state;
- строит или отображает видимую модель;
- не принимает самостоятельных решений о целях и захватах;
- не изменяет серверное физическое состояние.

Не обязательно создавать отдельный файл на каждый из перечисленных ролей в самом первом коммите. Важно не смешать эти обязанности так, чтобы последующее расширение стало болезненным.

## 9. Idle: что именно должно двигаться

Idle прототипа должен показывать поведение длинной гибкой цепи.

Желаемый визуальный характер:
- основание относительно спокойно;
- средняя часть слегка движется;
- кончик заметнее отклоняется;
- движение имеет инерцию и небольшое запаздывание;
- нет резких скачков между тиками;
- форма остаётся непрерывной;
- щупальце не вращается одним жёстким блоком вокруг основания.

Предпочтительно использовать непрерывную малочастотную динамику с пружинным/инерционным характером и ограничениями, а не простую синусоидальную ротацию всей модели.

Для настоящей физической системы нужно выбрать solver после исследования Sable и теста отдельной цепи. Возможные направления для сравнения:
- собственная цепочная симуляция на Verlet/XPBD;
- физические сегменты или constraints в Sable;
- гибрид: компактная собственная симуляция мягкой цепи плюс контакты/силы в системе SubLevel.

Не выбирай solver только потому, что его проще написать. Проверяй стабильность и стоимость на итоговое настраиваемое число щупалец (сейчас рассматривается шесть-восемь), доступ к коллайдерам, coordinate space и сетевую синхронизацию.

## 10. Координатные пространства

Это один из ключевых рисков проекта.

Возможные пространства:
- координаты сущности/мира Minecraft;
- локальные координаты физического SubLevel;
- логические координаты SubLevel;
- мировая поза физического объекта;
- координаты рендера с частичным тиком.

Перед любым столкновением или креплением к физическому кораблю точно определяй пространство каждой точки и каждого вектора.

Положение, направление, нормаль, сила и вращение — не взаимозаменяемые типы данных. Применение transformPosition к нормали или transformNormal к точке является ошибкой. Учитывай scale/rotation/translation, если соответствующая поза их содержит.

Не храни мировую позицию сегмента как будто она всегда совпадает с локальной позицией корабля. При движении, вращении или изменении физического SubLevel это приведёт к дрейфу.

## 11. Целевая коллизия с кораблём

В будущем видимое щупальце должно совпадать с физической цепью. Нельзя проверять только одну центральную линию, а затем рендерить значительно более толстую поверхность, которая визуально входит в корпус.

Целевой контракт столкновения:
- каждый сегмент имеет физический радиус/объём;
- столкновение учитывает толщину, а не только одну точку;
- узлы не должны бесконтрольно проходить через поверхность;
- при быстром движении нужны дополнительные проверки или подшаги, чтобы избежать tunneling;
- контакт должен учитывать вращение и перемещение корабля;
- решение контакта должно быть устойчивым при движении SubLevel;
- рендер должен использовать то же рассчитанное состояние, которое использует collision.

Фраза «ни одного проникновения» является желаемым качественным стандартом проекта. Реализация должна задавать проверяемые тестовые сценарии и честно фиксировать ограничения solver-а. Не обещай абсолютную невозможность penetration без доказательства.

## 12. Синхронизация

Игровая физика должна быть серверно-авторитетной, когда она влияет на корабль или игрока.

Нужно разделять:
- состояние, которое сервер обязан рассчитывать;
- данные, которые клиенту необходимо получить;
- данные, которые клиент может безопасно интерполировать;
- чисто визуальные эффекты, которые не влияют на игровой мир.

Не отправляй каждый render frame по сети. Используй разумную частоту обновления и interpolation. Не допускай независимого выбора цели на клиенте, если этот выбор изменяет игровой результат.

Прототип может использовать минимальный объём синхронизации, но архитектура должна позволять сохранить серверную авторитетность в будущих этапах.

## 13. Сеть, производительность и жизненный цикл

Проверь следующие условия:
- два клиента видят одну и ту же форму щупальца;
- spawn packet создаёт сущность корректно;
- после выхода из tracking range entity перестаёт рендериться корректно;
- при загрузке чанка нет дублированных узлов или старых ссылок;
- при удалении entity очищаются все связанные ресурсы;
- при выгрузке SubLevel нет ссылок на уже удалённый physics handle;
- при смене dimension данные не протекают между мирами;
- рендер не выделяет большие временные массивы каждый кадр без нужды;
- solver не выполняет тяжёлые проверки в обычном render tick;
- число сегментов и шагов симуляции измеряется, а не выбирается случайно.

## 14. Открытые технические вопросы

Уже решено и проверено:
- отдельная структура Gradle-модулей `kraken/common` и `kraken/neoforge`;
- самостоятельная сборка NeoForge JAR;
- модель владельца: Blockbench `.bbmodel`, десять sibling-групп сегментов и встроенная текстура 512x512;
- первый procedural idle solver и renderer;
- общий `SegmentPose`, который renderer уже использует;
- визуальная приёмка исходного idle владельцем.

Остаётся исследовать и подтвердить до реализации физического взаимодействия:
- конкретный публичный API для collision queries против блоков и тел Sable SubLevel;
- возможность и стоимость capsule/compound collision shapes в текущей версии Sable;
- правильный physics tick и допустимый бюджет для одного и восьми щупалец;
- серверно-авторитетное хранение/синхронизация сегментных поз;
- преобразование local/entity/SubLevel/world transforms при прикреплении щупальца к движущемуся кораблю;
- подход к блоковым, entity и ship collision, чтобы не смешивать разные collision pipelines;
- финальные радиусы/формы отдельных collider groups после debug-визуализации и теста модели.

Не заполняй эти пробелы предположениями, выдавая их за проверенные факты. Сначала исследуй точный API текущей версии и проведи целевые тесты. Подробная целевая архитектура сегментных форм описана в `docs/create-kraken/COLLISION_RIG_DESIGN.md`.


## 15. Actual first-prototype implementation

The first implementation lives in the new independent modules:
- `kraken/common`
- `kraken/neoforge`

The new mod id is `create_kraken`, and the first entity is `create_kraken:tentacle`. The NeoForge entrypoint registers a dedicated entity registry. The renderer is registered only on the client through the NeoForge mod event bus.

### Blockbench data path

The owner's original model is packaged at:
`kraken/neoforge/src/main/resources/assets/create_kraken/models/entity/tentacle.bbmodel`

It is a Blockbench 5.0 Free Model JSON file with a 512x512 embedded PNG. The model contains ten direct segment groups under `tentacle_root`, and forty-two cube elements in total. The group names begin with `segment_`; segment group origins are used as their pivots. Each cube face has an explicit UV rectangle, so the renderer reads face UVs rather than assuming a simple box-UV layout.

The loader indexes the JSON `groups` and `elements` arrays by UUID, walks the root node's direct children in `outliner`, then resolves each segment group's cube children by UUID. The embedded texture is decoded from its data URI and registered as a client DynamicTexture. This keeps the delivered model and texture in one file.

The group `tentacle_root` has an origin in the middle of the chain. It is only a container in the current model. The summon-space anchor is the origin of `segment_00_base`; the root group origin must not be substituted as the anchor. The user's hierarchy is intentionally ten sibling segment groups under the container, not a nested bone chain.

### Current chain simulation

`TentacleSimulation` stores eleven points for ten adjacent segments. The first point corresponds to the first segment's Pivot; the remaining points correspond to the following segment pivots and the model's final tip point. Rest lengths are taken from the model-space pivot distances and converted from Blockbench pixels to blocks at 16 pixels per block.

The current idle implementation applies a deterministic, slowly varying target offset whose amplitude increases toward the tip. The chain retains momentum with damping and uses iterative length projection to keep adjacent points near their rest lengths. The first point is pinned. Client rendering interpolates between previous and current simulation positions.

This is an initial lightweight chain approximation used to demonstrate continuous procedural motion. It is not yet a full XPBD solver, not a Sable rigid-body chain, and not a collision solver.

### Current entity and render behavior

`TentacleEntity` is registered under `MobCategory.MISC`. It disables gravity, vanilla movement and default collision for the prototype. It runs the idle chain update in entity tick. This is deliberately scoped to a visual test and does not yet attach to a physical SubLevel.

`TentacleRenderer` draws each Blockbench cube relative to its group's own Pivot and rotates that segment from its rest direction toward the current chain direction. It uses the original per-face UV rectangles and the extracted texture. This implementation is a first custom renderer and still requires in-game checking for face winding, normal orientation, UV orientation, culling and segment seams.

### Known current limitations

- No Sable physics integration yet.
- No collision with world blocks, ships, entities or players.
- No attachment to a moving or rotating SubLevel.
- No multiplayer-specific state synchronization for externally driven physical motion; current idle is computed locally from entity tick and UUID seed.
- The entity's visual bounds are fixed to a prototype-sized bounding box and should be revisited after the owner reviews the model scale.
- No dynamic model scaling.
- No eight-tentacle orchestration or central body.

Do not expand into ship interaction until the owner has reviewed the one-tentacle visual result and the chain update/render boundary is stable.


## 16. Результат первой сборки

Проверенный commit: `0af5951cbf7477650ec69b3ca7dc13d2478eb7f8`. GitHub Actions run [46319098640](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46319098640) успешно выполнил `:kraken:neoforge:build` на Java 21, Minecraft 1.21.1 и NeoForge 21.1.247. Скомпилированный JAR и sources JAR опубликованы как artifact `create-kraken-neoforge-1.21.1`; подробности и ограничения записаны в `docs/create-kraken/TEST_REPORT_001.md`.

Успешная Gradle-сборка подтверждает компиляцию и упаковку, но не подтверждает запуск игры, корректность рендера, UV, визуальную гладкость стыков или точность idle. До теста владельца не объявляй прототип игровым образом принятым.



## 17. Segment Collision Rig — следующий архитектурный этап

Владелец подтвердил визуальный прототип в игре и хочет отдельный хитбокс на каждый сегмент, а также возможность иметь несколько дочерних хитбоксов/сенсоров внутри группы сегмента. Рабочее название: **Segment Collision Rig** (segment-attached compound collider rig). Спецификация: `docs/create-kraken/COLLISION_RIG_DESIGN.md`.

Основной контракт: `TentacleSimulation` должен выдавать общий `SegmentPose` для каждого из десяти сегментов. И renderer, и `SegmentCollisionRig` используют один и тот же результат. Нельзя вычислять ориентацию модели и ориентацию коллайдера разными независимыми формулами.

Текущая модельная реализация создаёт десять `SegmentHitboxGroup`, а каждый Blockbench cube element становится отдельным `AccurateHitbox` box part. Для текущей `.bbmodel` это 42 части: десять основных BODY и 32 дополнительные DETAIL. Локальные границы получаются из `cube.from/to` относительно Pivot сегмента. Debug renderer использует тот же `SegmentPose`, что и модель. В будущем группы смогут содержать отдельные игровые каналы HURTBOX, INTERACTION_SENSOR, SUCKER_SENSOR и ATTACK_HITBOX.

Коллайдеры остаются логическими структурами внутри одной `TentacleEntity`; не создавать по одной Minecraft Entity на сегмент. Общий vanilla AABB сущности остаётся broad-phase областью и не заменяет точные сегментные формы.

Порядок: общий SegmentPose → перевод renderer на SegmentPose без изменения idle → десять data-only collider groups → debug visualization → отдельные игровые hit queries → исследование collision pipeline Sable/SubLevel → физические контакты. Не утверждать, что в Sable найден универсальный публичный API произвольного capsule-vs-SubLevel query: просмотренные исходники этого пока не доказывают.

Владелец одобрил текущий idle. Не менять его амплитуду, частоту, damping или модельную иерархию в том же изменении, где добавляются коллизии.



## 18. Accurate Hitbox — первая модельная реализация

Проверенный build commit: `b45834c74240b56b0901b5b31a66a34403e3ac60`. CI run [46322150689](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46322150689), artifact ID `15334381454`. Подробный отчёт: `docs/create-kraken/TEST_REPORT_004_ACCURATE_HITBOX.md`.

### Данные hitbox

- `AccurateHitbox` хранит индекс part, тип BODY/DETAIL и локальные min/max bounds.
- `SegmentHitboxGroup` хранит все части конкретной группы модели.
- `TentacleHitboxRig.fromModel(...)` проходит по десяти сегментам и каждому cube element в текущей Blockbench-модели.
- В результате: 10 групп, 42 box parts, 10 BODY, 32 DETAIL.
- Каждая локальная граница строится из того же `cube.from/to`, что используется при рендере геометрии, относительно Pivot сегмента.

### Debug preview

Клавиша K переключает визуализацию. BODY outlines зелёные, DETAIL outlines янтарные. Контуры рисуются внутри `TentacleRenderer` с использованием того же `SegmentPose`, что и видимая геометрия.

Текущая `TentacleHitboxRig` строится на клиентской стороне из загруженной модели. Это осознанно только первая визуальная/геометрическая стадия. Она не выполняет серверные проверки пересечений и не является Sable collision body.

### Следующий этап

После визуальной приёмки владельцем перенести модельные hitbox definitions в server/client доступный слой ресурсов/данных и реализовать authoritative queries против entity AABBs и collision shapes блоков. Не смешивать overlap detection с damage или физической реакцией. Для SubLevel сначала исследовать точный Sable API и координатные преобразования.


## 19. Vanilla F3+B debug visualization

The first Accurate Hitbox milestone used a custom K key mapping. That control is now removed. `TentacleRenderer` checks `Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()` and renders all 42 model-derived part outlines only while vanilla entity hitbox debug is enabled with F3+B.

The renderer uses the same `SegmentCollisionRig` groups and `SegmentPose` transforms as the server-side geometry. BODY remains green and DETAIL amber. No custom key mapping, client tick toggle, or message overlay remains.

Minecraft's own white entity AABB outline is still drawn by the vanilla dispatcher during F3+B. It is the single broad-phase/culling envelope required by Entity and is intentionally separate from the 42 segment OBBs. This change does not suppress or alter vanilla debug rendering.

The exact implementation and build result are in `docs/create-kraken/TEST_REPORT_006_F3B_DEBUG.md`.


## 20. Soft Tentacle Physics 001

The visual idle chain has been extended into a force-driven soft-body simulation without introducing ten rigid bodies.

### Chain state

- 11 dynamic nodes represent the base, nine intermediate joints, and the tip.
- Node 0 remains pinned to the entity's summon anchor.
- Ten distance constraints use small XPBD compliance to retain link length without a hard lock.
- Nine second-neighbour constraints resist sharp kinks with much higher compliance, so the chain can still bend.
- The solver uses four substeps and eight constraint iterations per game tick. Current XPBD compliance is `0.0005` for adjacent-node distance and `0.035` for second-neighbour bend constraints.

### Forces and procedural drive

- Gravity accelerates every free node.
- Water reduces effective gravity and applies stronger velocity damping, giving a buoyant, slower response.
- The previous low-frequency sine wave is retained as a spring-like muscle drive. It contributes acceleration; it no longer directly sets a node's position.
- Existing model hierarchy, Blockbench texture/UV data, and renderer transforms remain unchanged.

### Block collision response

Each solver contact pass builds world-space OBBs from the same 42 Blockbench cube parts and shared `SegmentPose`. Nearby block collision `VoxelShape` components are converted to world AABBs. OBB-vs-AABB SAT finds a minimum translation direction and penetration depth. The deepest contact per segment is resolved by moving its adjacent chain nodes; incoming normal velocity is damped with low restitution and tangential friction.

This is a soft-chain contact solver, not a collection of rigid segment bodies. The entity's vanilla `noPhysics` flag and broad-phase AABB remain unchanged; they are not used for the custom segment-level block response.

### Authority and synchronization

The logical server advances the solver and publishes the 11 node positions through `EntityDataSerializers.COMPOUND_TAG`. The client reads the synchronized node snapshot and interpolates it for rendering; it does not run a second independent physics simulation. The same node state is persisted in entity NBT for chunk unload/reload.

### Current boundaries

Only static Minecraft block collision is physically resolved. Entity overlap remains detection-only. Moving SubLevels/ships, Sable rigid-body forces, player/projectile hits, damage and severing are separate future stages. The first runtime acceptance must verify that gravity, water response and block contacts do not make the approved tentacle look like a rigid mechanical chain or cause contact jitter.


Build verification for Soft Tentacle Physics 001: **BUILD SUCCESSFUL**, workflow [46325318272](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46325318272), code commit `c8ab91bcf344983a1e8f3d82bd8c83a5ff6d3f1d`, artifact ID `15334784503`. See `docs/create-kraken/TEST_REPORT_007_SOFT_TENTACLE_PHYSICS.md`. Runtime acceptance is still pending.

## 21. Entity contacts, Sable ship contacts and debug impulse tool

This stage extends the 42-part OBB rig from static world blocks to dynamic counterparts.

### Player and entity response

`SegmentCollisionRig.resolveEntityContacts` broad-phases against the combined OBB bounds and performs OBB-vs-AABB SAT for candidate entities. The deepest contact is retained per tentacle segment and per target entity. Player contact is one-way: it does not correct or displace chain nodes; the player receives a stronger bounded `Entity.push` response away from the tentacle. Non-player pushable entities keep the current two-way response, with chain correction and a bounded push. Contact does not apply damage.

This keeps the tentacle as a soft chain. Entity collision does not create a rigid body per segment and does not use the entity's outer AABB as the narrow-phase collider.

### Sable/SubLevel ship response

`TentaclePhysicsHandler` tracks live server-side tentacles per level and is registered through `SableEventPlatform.INSTANCE.onPhysicsTick`. Each Sable physics callback checks world-space tentacle OBBs against nearby SubLevel geometry.

SubLevel blocks are stored in Sable plot storage rather than exposed as a BlockGetter by `ServerSubLevel`. For each candidate local block position, Kraken maps the local chunk through `ServerSubLevel.getPlot().toGlobal`, reads the stored block state from the parent `ServerLevel`, and retrieves its collision VoxelShape. Each shape is placed in SubLevel-local coordinates, transformed through `logicalPose()` into world-space OBB geometry, and tested against the tentacle OBB using SAT. The tentacle chain is corrected and a contact impulse is accumulated with `ForceTotal.applyImpulseAtPoint`, then sent to the appropriate `RigidBodyHandle`.

This is a Kraken-side collision pass; no Mixin or direct source modifications to Aeronautics/Simulated were required.

Known limitations: the callback tests current logical pose and current overlap. Explicit relative linear/angular velocity response and continuous collision detection are not yet implemented. A fast ship may tunnel or produce a different response than a stationary ship. Runtime validation and impulse tuning are required.

### Debug stick and block-break cue

`debug_stick` is registered in the Tools & Utilities creative tab, has a permanent enchantment glint, and deliberately deals no damage. Its right-click `Item.use` action raycasts the 42 exact OBB parts and selects the nearest intersected segment. That segment applies a lateral impulse to adjacent chain nodes, away from the player, through `TentacleSimulation.applyExternalImpulse`. The tool does not intercept vanilla attack input.

The chosen future block-break sound is `SoundEvents.WITHER_BREAK_BLOCK` (`minecraft:entity.wither.break_block`). `TentacleEntity.playBlockBreakSound(BlockPos)` is the shared sound entry point. Block destruction is not part of this stage, so the helper is not called by gameplay yet.

### Build and verification state

Build passed on code commit `0d68261aa3dcca133c928b36e0ed3ee8670c787e` with workflow [46327716781](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46327716781) and artifact ID `15336389356` (SHA-256 `d918af924e43295512101df8948dd07809b4fce9eded3b74b7ac355b2c7b6b6e`). The artifact verifies compilation and packaging only. No Minecraft runtime test was performed for entity contacts, Sable ship contacts or the debug stick. The subsequent stiffness and one-way player-contact tuning is recorded in `TEST_REPORT_009_TENTACLE_STIFFNESS_PLAYER_CONTACT.md`. See `docs/create-kraken/TEST_REPORT_008_DYNAMIC_CONTACTS_DEBUG_STICK.md`.

## 22. Moderate stiffness and one-way player contact tuning

The current solver was tuned to feel firmer without becoming a straight rod:

- Distance compliance changed from `0.0008` to `0.0005`.
- Second-neighbour bend compliance changed from `0.07` to `0.035`.
- Constraint iterations increased from six to eight per substep.
- Four substeps, gravity, water buoyancy/damping, inverse-mass profile, idle wave frequencies/amplitudes and muscle drive remain unchanged.

Player collision is now intentionally one-way. Player overlap is still detected by the 42 OBB rig, but Player contacts are excluded from chain-node correction. The player receives a stronger bounded push away from the tentacle. This means a player cannot shove the tentacle away simply by walking into it. Non-player pushable entities retain their existing two-way response, pending a separate physical-object interaction design.

This is a tuning pass, not runtime-approved physics. Build success confirms compilation and packaging only. Owner testing must judge whether the chain now feels like a living tentacle rather than cotton or a rigid bar.

Build verification: **BUILD SUCCESSFUL**, commit `2d20847d68734a6c2c69c4dccd1b9e127b05bc9d`, workflow [46328837118](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46328837118), artifact `15337425454`. Full runtime checklist: `TEST_REPORT_009_TENTACLE_STIFFNESS_PLAYER_CONTACT.md`.

## 23. Firm player collision, crushing and stronger ship impulse

### Chain stiffness

The current solver uses ten constraint iterations per substep, distance compliance `0.0004`, second-neighbour bend compliance `0.0555`, and idle muscle-drive strength `0.0554`. Four substeps and the existing gravity, buoyancy, damping, rest lengths, mass gradient, and idle wave frequencies/amplitudes are unchanged. This is a measured incremental increase over section 22, not a rigid-body conversion.

### Player collision and crushing

Player contacts are excluded from `deepestBySegment`, so player overlap never displaces tentacle nodes. The actual response is handled by `TentaclePlayerCollisionEvents` on `PlayerTickEvent.Post`, not from the tentacle's entity tick. This ordering is intentional: it resolves contact after the player's own movement has completed, avoiding the previous timing in which a later player tick could move the player back through the tentacle.

The post-player-tick event queries the player's current AABB against the exact 42-part OBB rig, takes the deepest penetration, and uses collision-aware `Player.move(MoverType.SELF, ...)` to separate them. Crush time is accumulated per player and per tentacle only when world collision blocks most of that movement and overlap remains after the move. After 10 consecutive blocked-overlap ticks, `DamageSources.cramming()` applies 6 damage every 10 ticks while pinned. Successful separation or loss of overlap clears the timer. Ordinary touch remains non-damaging.

`TentacleSimulation.applyPendingEntityImpacts` now handles non-player pushable entities only; it no longer attempts to move players or manage their crush timers.

### Debug tool

`TentacleSimulation.applyExternalImpulse` scales its current external impulse input by 3.5. At present the debug stick is the only caller. It still selects the exact OBB hit and injects velocity into adjacent chain nodes; it does not bypass the solver.

### Aeronautics ship-body contact

The Sable/SubLevel pass is the physical ship adapter. It uses each tentacle OBB to query the ship's stored block collision VoxelShapes, converts local shapes into world space through `logicalPose()`, corrects the chain at contact, and applies a point impulse through `ForceTotal.applyImpulseAtPoint` to the associated `RigidBodyHandle`.

The impulse formula is now capped at 0.95 and uses a stronger base and penetration coefficient. This improves the physical response of actual Sable-backed ship SubLevels. It does not claim generic collision with unrelated physics-body types, non-block kinematic children, or independent moving objects. Relative linear/angular velocity and continuous collision detection remain future work.

### Verification

Implementation commits: `9a5c3e955d635c67bc7590504c9267a21732653c` and `429d161d0efd6c5d4aa2b8728e82d6d66553a818`. GitHub Actions run [#64](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46332234548) passed `:kraken:neoforge:build` and uploaded artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46332234548/artifacts/15338665957), ID `15338665957`. CI confirms compile/package only, not Minecraft runtime acceptance. Full test record: `TEST_REPORT_010_HARD_CONTACT_CRUSH_AERONAUTICS.md`.

## 24. Post-player-tick contact resolution and Sable world-space query

### Player collision ordering

The previous player response was attempted from `TentacleSimulation` during the tentacle entity tick. This ran before the player's own movement finished, so the next player tick could re-enter the tentacle. The player path is now separated into `TentaclePlayerCollisionEvents` and runs on `PlayerTickEvent.Post` on the logical server.

The event retrieves tracked tentacles for the player's level, queries the player's current AABB against the 42 OBBs, resolves the deepest penetration with collision-aware `MoverType.SELF` movement, then applies the outward velocity push. Player contacts remain excluded from chain-node correction.

Crush state is held in a weak player-keyed map with tentacle UUID entries. A timer advances only when outward movement is substantially blocked by world collision and the player still intersects the OBB rig after movement. Ten consecutive blocked-overlap ticks trigger 6 cramming damage, then every ten ticks while pinned. The timer clears when overlap or blocked state ends. `TentacleSimulation` no longer owns player collision or crush timing.

### Sable world-space SubLevel discovery

The previous `findContainingSubLevel` used `Sable.HELPER.getContaining(level, worldPosition)`. That method resolves the plot allocated to a storage chunk, not whether a physical SubLevel's world-space bounds intersect the tentacle OBB. It is not a valid broadphase query for world-space tentacle OBBs.

The replacement `findIntersectingSubLevels` builds a Sable `BoundingBox3d` from each hitbox world AABB and calls `Sable.HELPER.getAllIntersecting(level, bounds)`. On the server this reaches `SubLevelPhysicsSystem.queryIntersecting` and the SubLevel container's world-bound intersection query. Each live `ServerSubLevel` result is then handled by the existing precise pass:
1. Convert the hitbox world AABB into SubLevel-local bounds through inverse `logicalPose()`.
2. Enumerate local block coordinates.
3. Map local chunks to plot storage using `getPlot().toGlobal()`.
4. Read block collision VoxelShapes from the parent level at storage coordinates.
5. Transform each shape through `logicalPose()` and SAT-test against the tentacle OBB.
6. Correct the chain and apply the point impulse to the matching `RigidBodyHandle`.

This repairs broadphase discovery without changing the exact 42-part rig. It is still a SubLevel block-geometry adapter, not universal collision against every Sable arbitrary physics object or every kinematic child.

### Build

Code HEAD `90270e3f430619c976337f76eb97c5ee83747e11`. **BUILD SUCCESSFUL.** GitHub Actions workflow [#68](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46333685783) passed `:kraken:neoforge:build` and uploaded artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46333685783/artifacts/15338594964), ID `15338594964`. Artifact ZIP SHA-256: `ab00cd6708fa3f924b656d4013c964a08a58308b24f12602621527a2b62dde7f`. Mod JAR SHA-256: `ac6ee9b7fbceff225bb2ca49566b0f7bbd6bcb5dd1863f4e3858f0328d31cc31`. CI confirms compile and packaging only, not Minecraft runtime acceptance.

Runtime acceptance must be recorded separately after owner testing. Full checklist: `TEST_REPORT_011_PLAYER_COLLISION_SABLE_WORLD_QUERY.md`.

## 25. Collision pipeline diagnostics

The previous collision updates did not produce the expected in-game result. The next step is to identify the exact failing stage before editing physical parameters.

### Player path

Player event registration is now explicit through `NeoForge.EVENT_BUS.addListener(TentaclePlayerCollisionEvents::onPlayerTickPost)` in the mod constructor. The listener combines the tracked tentacle set with nearby loaded tentacle entities so the log can distinguish event registration, tracking and loaded-entity discovery.

The player pass measures:
- OBB parts within 2 blocks of the player;
- broadphase AABB candidates;
- exact SAT contacts;
- maximum penetration depth;
- tracked vs nearby-loaded tentacle counts.

It attempts up to four separation passes against the deepest current penetration. Crush gating remains blocked world movement plus persistent post-move overlap. The model OBB geometry and solver stiffness are unchanged.

### Sable / Aeronautics path

The Sable callback logs whether it runs for the parent dimension and how many tentacles are tracked. The ship contact pass now reports:
- 42 expected OBB queries;
- unique SubLevels found through `Sable.HELPER.getAllIntersecting`;
- total candidate SubLevels returned;
- local block positions tested;
- non-empty block collision shapes;
- shape AABB overlaps;
- exact OBB SAT hits;
- point impulses applied;
- count of Sable `ArbitraryPhysicsObject` entries.

The current force adapter still applies to block geometry within `ServerSubLevel`. Arbitrary physics objects are only counted for diagnosis and do not yet receive tentacle contacts.

### Probe interpretation

See `TEST_REPORT_012_COLLISION_PIPELINE_DIAGNOSTICS.md` for the log marker interpretation table. A missing first-stage log indicates callback/tracking failure; nonzero broadphase counts with zero SAT counts indicate geometry/test failure; SAT contacts plus applied impulses with no ship response indicate the final rigid-body force stage.

### Build

Code HEAD `dce66ea3b82fddfdbfd19c2192e907a27d36dc25`. **BUILD SUCCESSFUL.** GitHub Actions workflow [#75](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46335036185) passed `:kraken:neoforge:build` and uploaded artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46335036185/artifacts/15339602384), ID `15339602384`. Artifact ZIP SHA-256: `99c91a1fce7d509c44ee0671fb0cde93367f1ae711e85ec73147e57e6c4357a4`. Mod JAR SHA-256: `7d3c8ad15dbdd7ababb47d21c0ce9651fe84f0bf1ac2db02fe750a0aa6cb46c4`. CI confirms compile and packaging only; Minecraft runtime behavior is not verified.

No runtime behavior is claimed until the owner performs the diagnostic pass and the matching log counters are reviewed.


## 26. Sable plot-storage coordinate correction and player movement probes

The latest runtime log showed that Sable broadphase lookup eventually returned one SubLevel and the resolver iterated hundreds of positions, but all retrieved collision VoxelShapes were empty. The cause was a second plot offset: `toLocalBounds` already applies the inverse SubLevel logical pose and returns coordinates in the plot's storage coordinate space, while the previous `toStoragePosition` called `plot.toGlobal` again. Sable's `LevelPlot.toGlobal` is only for coordinates local to the plot. The extra conversion shifted lookups into the wrong storage region.

The resolver now uses the transformed `blockPos` directly for `ServerLevel.getBlockState` and `getCollisionShape`. Sable's server chunk-cache integration maps those plot-storage chunk coordinates back to the corresponding plot chunk.

The Build #75 player counters confirmed SAT contacts but did not expose the result of `Player.move`. Build #77 adds requested/accepted separation diagnostics and remaining penetration. It intentionally does not change player response behavior yet.

Code commits: `42cedb7cdfcaeca9f3959d8e64f3691abdf143a2` (Sable lookup fix), `2efb5cb11679dca0d6d58e356ebc13e8e27fa168` (player response probes). Build #77 passed workflow [46430248788](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46430248788), artifact ID `15382968551`. This remains compile/package verification only; runtime results are pending. See `TEST_REPORT_013_SABLE_PLOT_STORAGE_COORDINATES.md`.


## 27. Native block-like player movement colliders

The previous post-tick player correction has been replaced. A Mixin on `Entity.collectColliders(Entity, Level, List<VoxelShape>, AABB)` adds the nearby tentacle parts to the movement collision list for Player entities on both client and server.

Each part's world AABB is converted to a VoxelShape. The ordinary vanilla movement solver consequently handles all axes, including downward clipping/landing, side blocking, step-up candidate checks, and standing on a tentacle surface. This avoids the old arrangement where the server moved the player after movement while the client predicted movement without those obstacles.

The authored 42 OBB rig remains the source geometry, and the Sable ship contact path is unaffected. The player collider is an axis-aligned enclosing box for each OBB, since the vanilla VoxelShape movement API is axis-aligned. This intentionally trades some tightness around rotated parts for predictable block-like movement. These shapes are virtual and do not alter world block states.

The old `TentaclePlayerCollisionEvents` post-tick push handler and its registration are removed. Runtime diagnostic marker: `[Create Kraken player collision shapes]`. Full behavior and test checklist: `TEST_REPORT_014_BLOCKLIKE_PLAYER_COLLIDERS.md`.


## 28. Build #84 packaging verification

GitHub Actions build #84 passed on code commit `02adc0cecc23b495b55ee486f545e50ba1b7e971`. The produced JAR contains `EntityPlayerCollisionMixin.class` and `create_kraken.mixins.json`; the config is registered in `neoforge.mods.toml`. The previous post-tick push event class and registration are removed.

The Mixin AP reports that this standard ModDevGradle compile has no obfuscation mapping data for `collectColliders`. This is a compile-time mapping diagnostic, not proof that runtime injection works or fails. Only an actual Minecraft launch and movement test can settle that. Keep the test status separate from CI build success.


## 29. Central body, rotating tentacle mounts and cooperative AI

### Model assets and locators

There are two primary authored model assets: a central body and the reusable tentacle. The body asset contains named mount locator groups. Each locator defines a body-local pivot position and neutral orientation. Its final outliner names and hierarchy are intentionally deferred until the actual body .bbmodel is available.

The decorative beak belongs to the body presentation for now. It has no attack, gameplay collision or target interaction in this stage.

### Mount transform

The tentacle-side base is the root segment (segment_00_base) and the pinned first chain node. It attaches to a body-side rotating socket. Compose the socket world transform from body world pose, body-local locator pose and runtime joint rotation. The first chain node follows the socket position; the root tangent/orientation follows the socket orientation. Downstream nodes remain governed by the XPBD solver and do not receive the socket rotation as a rigid transform of the entire chain.

One authoritative socket pose must be shared by the server simulation, collision rig and renderer. The attachment must persist through save/load using parent Kraken identity plus a stable mount identifier/index; spawning once at the initial socket position is not enough if the body can later move.

The joint axes, angular limits, and motor-versus-torque implementation remain open pending the owner's body asset and movement tests. Do not invent those values early.

### Variable tentacle count and coordination

The final count is undecided (six is currently more likely; eight remains possible). Enumerate the available body locators and instantiate a common tentacle implementation for each active mount. Do not hardcode a fixed count into the entity or AI architecture.

A per-Kraken KrakenMind coordinates shared target awareness and tasks. It assigns roles and reservations so multiple tentacles do not duplicate pursuit unless a task explicitly needs multiple contributors. Each TentacleBrain owns its local behavior and motion intent. TentacleSimulation continues to own chain physics and consumes the mount boundary pose; the coordinator never writes individual chain-node coordinates.

Full design and implementation order: KRAKEN_BODY_AND_TENTACLE_MOUNT_DESIGN.md.


## 30. TentacleBrain and KrakenMind — first cooperative AI pass

### Ownership

Each `TentacleEntity` owns one `TentacleBrain`. `KrakenMind` is a coordinator per parent Kraken UUID, not a node animator. `TentacleEntity.attachToKraken(UUID ownerId, int socketIndex)` supplies the stable owner/mount identity; these values are saved in NBT. An unmounted standalone tentacle defaults to its own entity UUID as the owner group.

### First target behavior

The initial target type is `Mob` only. The first local states are `IDLE`, `APPROACHING`, and `CONTACT`. `CONTACT` means the current tip is within the approach radius; it does not yet mean a grab or attack.

Every 10 game ticks the mind:
1. asks each tentacle brain for up to twelve reachable Mob candidates;
2. retains valid existing assignments first, to avoid target thrashing;
3. builds the remaining tentacle/target pairs;
4. sorts pairs by current tip distance plus a small root-distance penalty;
5. reserves one tentacle per target UUID within this Kraken group;
6. leaves unmatched tentacles idle.

This is a greedy one-to-one assignment for the first Mob-approach prototype. It is not the final ship-task allocator. Later ship interaction can assign different roles/contact slots to multiple tentacles on the same physical target.

### Physics boundary

The brain outputs a desired world-space tip position. The simulation converts the error to local space and adds a bounded steering acceleration with influence increasing toward the tip. It never writes positions directly. XPBD continues to solve the chain, constraints, gravity, water response, block/entity contacts and rendering state. Server simulation remains authoritative; synchronized node positions carry the resulting motion to clients.

### Scope boundary

Players are excluded from the candidate scan. There is no attack, damage, capture, ship recognition, ship task board, central body entity, body socket rotation, or multi-role task allocation in this first pass. A standalone tentacle can test approaching one Mob; group assignment is only testable after a future body entity attaches multiple tentacles to the same owner UUID.

Build #93 passed on code commit `258ae023e937ddc9663db7625f92c0e5ce3f9c0f`. See `TEST_REPORT_015_COOPERATIVE_TENTACLE_BRAIN.md`.


## 31. Future capture, attack and escape behavior contracts

See `TENTACLE_COMBAT_CAPTURE_BEHAVIOR.md` for the complete owner-approved behavior specification. The following are technical invariants for its eventual implementation.

### Enclosure escape

Add an explicit enclosure/stall detector that distinguishes a true multi-direction block enclosure from ordinary contact with one wall. The response sequence is recoil, rear brace contact, then a short forward burst that destroys only eligible blocks intersecting the burst path. The burst must use the previously agreed short sound cue; recover the exact existing asset/registry ID before implementation. Do not substitute an explosion or generic destruction sound.

### Wrapping capture

Capture is a multi-segment chain task. A set of segments/contact points progressively wraps around the target body and closes into a restrained state. The target is not a passenger and is not attached to the tip. No teleport-based positioning. The server owns target restraint and all contact/impulse decisions; clients interpolate the same chain state. Target dimensions and wrap geometry are derived from the target bounding volume and actual tentacle geometry.

### Slam and throw

Slam requires a wrapped target and a verified solid support surface. The support can be ordinary world collision or a ship-deck shape transformed through the relevant SubLevel pose. The target must not be considered slammed against air or unsupported water. Throw release is synchronized to the procedural opening/uncoiling phase and transfers actual chain/release velocity plus the intentional impulse; it must not teleport the target.

### Severed ragdoll

Severing the tentacle holding a player clears that capture and transfers the tentacle to a detached ragdoll lifecycle. The detached appendage no longer accepts KrakenMind tasks, remains for 12,000 game ticks (10 minutes at 20 TPS), floats at the water surface while in water, then despawns.

### Scale and state ownership

The owner is resizing the current model smaller. Derive rest lengths, reach, collision shapes, contact locations, retreat distance and attack geometry from the parsed asset and chain simulation. Keep deliberately time-based tuning separate from scale-based distances. Extend TentacleBrain/KrakenMind with explicit task ownership and progress rather than putting per-node animation commands in KrakenMind. TentacleSimulation remains the owner of chain physics.

Suggested future states include WRAPPING, RESTRAINING, SLAM_PREPARATION, SLAM_IMPACT, THROW_PREPARATION, RELEASING, ESCAPE_WINDUP, ESCAPE_BURST, SEVERED_RAGDOLL and RECOVERING. These are conceptual state buckets; exact enum shape can be decided when implementation starts. Current code still only approaches Mobs and has none of these features.


## 32. Player corner-penetration SAT correction

`EntityPlayerCollisionMixin` now has a second injection at the tail of `Entity.move`. The existing vanilla `collectColliders` VoxelShape integration remains unchanged. After player movement, the mixin performs up to four SAT separation passes against the exact segment OBBs, rejects candidate corrections that collide with world blocks, and removes velocity directed into the contact normal. This is intended to close the shallow-angle corner penetration reported by the owner without removing top-surface support from the existing block-like collider layer.

The new server diagnostic is `[Create Kraken player SAT resolver]`. Build #95 passed for code commit `43f6cceebfbe05912ccc87491981798fd546bd79`. This code is not runtime-approved until the owner verifies diagonal approaches, standing, moving idle contacts and wall-adjacent cases. Details: `TEST_REPORT_016_PLAYER_CORNER_PENETRATION.md`.

## 33. Target steering strength

The initial target steering gain was too weak in the owner's first behavior test. Current tuning uses `TARGET_MUSCLE_STRENGTH = 0.075` (previously `0.018`). Per-node influence is `weight * (0.35 + 0.65 * weight)`, which retains a stronger tip pull while making the middle and proximal chain participate. The steering error cap is `maximumReach() * 0.55`, so it adapts to the parsed chain scale rather than retaining a fixed world-block constant.

This only modifies target-seeking drive. The accepted idle drive, XPBD constraints/compliance, damping, gravity and solver iteration schedule are unchanged. Runtime tests should watch for overshoot/oscillation around the target and confirm the idle baseline is unchanged. See `TEST_REPORT_017_STRONGER_TARGET_PULL.md`.


## 34. Local obstacle-aware target steering

`TentacleBrain` now performs a block-collision ray test from the current tip to its Mob target. A clear line uses the target anchor directly. An obstructed line produces a local waypoint search around the first blocking block's actual `VoxelShape` bounds. Each candidate must have a clear first leg from tip to waypoint, remain within the chain's model-derived reach, and avoid an excessive detour away from the target. Its score adds penalties for an occluded second leg and for sharp turns relative to the current tip tangent and the next leg.

The selected waypoint is retained while the first leg remains clear, preventing per-tick direction thrashing. A substantial target displacement or a newly blocked waypoint causes replanning. If every candidate is rejected, the brain enters `BLOCKED`, returns the current tip position as its desired goal (zero target-directed error), and retries after a short delay. New states are `NAVIGATING` and `BLOCKED`.

`TARGET_MUSCLE_STRENGTH` is now `0.055`, replacing Build #96's `0.075`. This parameter affects target-seeking acceleration only. Idle drive, XPBD compliance/iterations, environmental forces, block/entity contact solvers and shared segment poses are untouched.

Limit: this is a local first-obstacle waypoint planner. It does not guarantee a route through complex multi-room geometry or narrow spaces that cannot accommodate the chain. The physical XPBD chain and block contact solver remain authoritative; the planner proposes a tip goal and never writes node positions. See `TEST_REPORT_018_OBSTACLE_AWARE_APPROACH.md`.


## 35. Living cephalopod sensory and movement layer

### Perception and target selection

`TentacleBrain` now works with `LivingEntity` rather than `Mob`, so Players and Mobs share one target pipeline. Spectator Players are excluded. Target acquisition requires a clear block-collision ray from the current tip to the nearest point on the candidate AABB. This removes omniscient acquisition through opaque blocks.

The target anchor is the closest point on the target's body bounds to the tip, not its center. The brain refreshes observations every five ticks, estimates velocity from successive visible samples, smooths/caps that estimate and limits prediction to three ticks. When visibility is lost, it uses the last observed body position for at most 35 ticks, then forgets the target and resumes searching. The target reference is retained for assignment identity, but current hidden entity position is not read during memory.

### Searching, progress feedback and route memory

When unassigned, the brain emits a slow, deterministic, scale-relative search sweep around the rest-tip location and supplies a low steering gain (`0.009`) rather than the approach gain (`0.055`). The existing procedural wave and XPBD integration remain active.

During approach, the existing local voxel-shape waypoint planner remains. A progress monitor detects a stalled tip; when recent collision snapshots contain block contacts, it evaluates a detour around the nearest contacting block. A blocked or rejected waypoint is remembered briefly and penalized to discourage repeating the same failed route. If there is no viable path, target pull pauses and retries.

### Scale propagation

`TentacleModelScale.MODEL_SCALE` currently equals `0.5`. The renderer scales each segment's local geometry after translating to its already-scaled simulated start, avoiding double-scaling world translations. Debug hitbox outlines use the same local scale. `SegmentCollisionRig` multiplies each model-derived center and half extent by the scale, while `TentacleSimulation` scales rest nodes, idle-wave displacement and contact correction. Thus mesh, OBBs, rest lengths/reach and local procedural motion stay aligned.

The current committed `tentacle.bbmodel` resource has not been replaced in this pass. The rest-pivot table still matches that committed asset. When the owner's revised model is introduced, verify segment hierarchy/pivots before accepting it; any changed pivot layout must be synchronized with the simulation rest nodes.

### Biological grounding

Use traveling bend/stiffening waves, locally sampled target information, short sensory memory, exploration sweeps and contact-driven replanning as cephalopod-inspired behavior. Do not present this as a biological brain simulation. Squid jet propulsion and fin motion are whole-body locomotion and should be implemented with the later mantle/body controller, not as an arbitrary force on a detached tentacle.

Build and owner runtime acceptance remain separate. Full test matrix: `TEST_REPORT_020_LIVING_CEPHALOPOD_BEHAVIOR.md`.


## 36. Damped appendage motor, model variants and capture lifecycle

### Per-entity scale

`TentacleModelScale` defines `SMALL_SCALE=0.5` and `BIG_SCALE=0.634`. The existing `tentacle` ID remains a Big alias; `tentacle_big` and `tentacle_small` are explicit IDs. Each `TentacleEntity` constructs `TentacleSimulation(modelScale)`, which builds its own rest-node array, link lengths and bend lengths from the shared pivot table. Rendering, debug outlines and `SegmentCollisionRig` use `entity.getModelScale()`; entity type AABBs are sized to approximately 20.0 and 15.8 blocks in height.

### Motor stabilization

The controller filters and rate-limits its requested tip goal, and the Verlet motor uses target position error with tip-velocity feedback. Acceleration is capped, and each node's displacement per substep is clamped relative to its own rest link length. Air/water damping is stronger, while the idle muscle/wave drive is slower and weaker. During capture the target-seeking motor is disabled and idle wave drive is suppressed as wrap progress rises.

The values are deliberate control limits, not claims about exact squid muscle coefficients. The simulation remains authoritative for positions, chain constraints, gravity, collision and render synchronization.

### Capture and release phases

`TentacleBrain` owns the phase timing and target identity. `TentacleSimulation` receives a target AABB and a continuous wrap-progress value, then applies a spring goal to the distal nodes along a model-scaled horizontal coil around the target bounds. It does not set nodes directly.

At wrap completion, `TentacleCaptureManager` claims the `LivingEntity`. A Mixin at `Entity.move` blocks movement while the server-side capture claim exists; player collision-shape insertion and the SAT ejection pass are bypassed during that interval. Hold duration is selected per capture in the 55–145 tick range. During throw, the chain's progress decreases over 14 ticks; at opening completion the target is released with an outward impulse plus 28% of measured tip velocity. The remaining opening/recovery progress continues for 18 ticks.

The manager is an in-memory, server-thread prototype. Persistence through world reload, reconnect ownership, disconnection/death cleanup and multiplayer synchronization need runtime testing. No damage, slam, severing or ragdoll is added in this pass.

### Biology and limits

Research supports short-range local sensory control, distributed arm/limb neural organization and contact-based search. Squid prey-strike tentacles are specialized for very fast extension; the current controller intentionally uses a much slower, damped motor because this project needs a controllable wrap-and-hold appendage rather than a high-speed feeding strike.

Sources: https://pubmed.ncbi.nlm.nih.gov/37793413/ ; https://pmc.ncbi.nlm.nih.gov/articles/PMC10620692/ ; https://www.nature.com/articles/s41467-024-55475-5

Full runtime matrix: `TEST_REPORT_021_CONTROLLED_CAPTURE_THROW_AND_SIZE_VARIANTS.md`.


## 37. Owner reset — Build #104 foundation with triangular wrap, lift, rotating base and correct render bounds

The active restart branch is `rebuild/build104-foundation`, created directly from Build #104 commit `f9d8f1f7c94a3a948d7750e4844e1c476265077a`. This is a deliberate near-reset. Do not bring the experimental Player movement/passenger/THROWN controller changes from the later Build #105–115 branch into this branch.

### Preserve Build #104 capture

`TentacleCaptureManager.java` and `EntityPlayerCollisionMixin.java` are unchanged byte-for-byte from Build #104. Player and Mob restraint continues through the original server-side `LivingEntity` capture claim and the original `Entity.move` Mixin substitution. There is no passenger mount, post-tick Player movement controller, repeated Player teleport correction, separate throw registry or scripted movement trajectory. Existing WRAPPING/LIFTING/HOLDING/WINDUP/THROWING/RECOVERING phases remain.

The Player lift height is made more visible: `max(2.4 blocks, 1.35 × Player height)`. Mob lift retains the Build #104 rule.

### Three actual terminal links make the triangle

Only model segments 7, 8 and 9 participate in the terminal wrap. Chain nodes 7–10 are guided to the three vertices and closing endpoint. Triangle angles are precomputed from the actual rest lengths of the three terminal links using triangle geometry, so the closing node returns to the first vertex without assuming equal segment lengths or equal angles.

The triangle is a spring goal for the real XPBD chain, not a second render mesh or an auxiliary hitbox. Only bend constraints adjacent to the final three links are softened during wrapping. Segment distance constraints remain active, and the proximal seven links retain their usual solver behavior.

### Rotating base

The pinned root remains at the same world position. With no target, the base slowly sweeps in yaw at 0.32 degrees per tick. With a target, it smoothly turns toward the target direction at a capped 2.4 degrees per tick. Rotation is held during wrap, lift, hold, wind-up, throw and recovery so the grip does not turn away from the held target. The existing yaw transform remains shared by simulation, renderer and OBB hitboxes.

### Root AABB, light probe and culling

The root Entity remains `noPhysics` and non-pushable. Its tall engine AABB stays available for indexing and AI broad-phase queries, but is not a physical tentacle collider; physical interaction remains the 42 model-derived segment OBBs.

The renderer's culling box is now the union of all 42 OBB bounds over the previous/current chain poses, expanded for interpolation and the current yaw interpolation. The default frustum check therefore follows the visible tentacle silhouette rather than only the root Entity AABB.

The light probe is sampled near the base instead of the high default eye-height position. A block covering the high eye-height should therefore not force the whole tall model to sample dark lighting.

### Early idle motion

The early Build #99 traveling-wave frequency and amplitude profile and its 0.024 idle muscle strength are restored, while Build #104 air/water damping and per-node speed limits are kept. This restores visible sway without reverting to the faster, weakly damped earlier solver.

See `docs/create-kraken/TEST_REPORT_022_BUILD104_FOUNDATION_ROTATING_BASE_TRIANGLE_AND_CULLING.md`. Compile/package verification and owner runtime acceptance must be recorded separately.


### Build #116 compile/package verification

**SUCCESS** on restart branch commit `c14caabe83688528879895854b5e4763d746fa51`; GitHub Actions [Build #116](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46516192183), artifact ID `15425271574`.

- Artifact ZIP SHA-256: `50a3b8e2261866ad76b0b974286e1d5b43a6422ad43e192976504b2b3c61b2d4`
- Mod JAR SHA-256: `42f2c80fbc0bb96ebd25bbcf10d4fa5af9b962ff52e8aada6ed0787a05faa4422`
- Sources JAR SHA-256: `2695b937d1580b76d7f67c8634979bf490230827eb483b9a3854f58ec142c19c`

The downloaded ZIP and both JARs were inspected. The Sources JAR's Git blob hashes for `TentacleCaptureManager.java` and `EntityPlayerCollisionMixin.java` match Build #104 exactly, confirming the original capture/restrain route was preserved. The updated triangle simulation, brain, base Entity and segment collision rig are present in the artifact. CI verifies compilation and packaging only; the owner still needs to check the result in Minecraft.


## 38. Build #117 — body contact, reliable triangle closure, 10-block lift and stable motion

Build #117 continues from the Build #104 foundation. It keeps the same server-side capture claim and `Entity.move` displacement substitution; it does not add passengers or a separate Player movement controller. It corrects the approach/contact geometry and adds a narrow collision exception for the actual throw flight.

### Approach into the body, not above the head

The target approach anchor clamps X/Z to the nearest point on the target AABB, but its Y coordinate is now the vertical center of the body. A tall tentacle whose tip begins above a Player or Mob therefore approaches the chest/body region rather than the top face of the AABB. Candidate scoring is primarily the distance from the tentacle base, with a smaller tip-distance term. The maximum acquisition distance is 90% of the physical chain reach. KrakenMind may replace a still-valid target when a new visible candidate is at least 0.8 blocks better by score; this prevents retaining a much farther target while a closer candidate is available.

### Contact and capture

WRAPPING starts on SAT contact between the target bounds and the OBBs of the final three model segments (indices 7–9). It no longer depends on the tip's point-distance reaching a near-zero threshold. During approach/contact solving, the collision solver does not apply its normal entity push impulse to the currently assigned target, so the mob is not pushed away from the tentacle that is trying to capture it. The existing target capture/restrain sequence remains.

The terminal wrap spring is strengthened to `0.95`, and WRAPPING lasts 30 ticks before lift begins. The triangle still consists of the final three real XPBD links; no extra rendered ring or auxiliary hitbox is introduced.

### Lift all LivingEntity targets to about 10 blocks

Players and Mobs now use one shared model-scaled lift rule: `min(10.0 blocks, 0.65 × maximum chain reach)`. LIFTING lasts 24 ticks with smooth-step progression. This duration is chosen against the existing capture manager's 0.65-block-per-tick displacement cap, so the requested lift is physically reachable within the phase rather than asking for a large movement over only 12 ticks.

### Collision during a throw

During capture, the original captured-entity collision bypass remains. After release, a Player moving outward from the throwing tentacle at horizontal speed of at least 1.2 blocks/tick is ignored by that same tentacle's virtual voxel colliders and post-move SAT separation while the velocity remains outward. This lets the launch clear the tentacle instead of immediately clipping against its OBBs. World-block collision and collision with other tentacles remain active. This is a direction/speed filter, not a fixed scripted trajectory or passenger state.

### Smoother root rotation and render cost

The base uses a damped angular-velocity controller: target-facing speed is capped at 1.2 degrees per tick, idle sweep is 0.12 degrees per tick, and angular velocity eases with response 0.14. The entity tracking update interval is one tick so the slow yaw updates are not delivered in three-tick jumps. The 42-OBB culling envelope is cached once per client tick rather than rebuilding 84 transformed OBBs every time the renderer asks for a frustum bound.

See `docs/create-kraken/TEST_REPORT_023_TARGET_CONTACT_LIFT_AND_MOTION_STABILITY.md`. Build #117 is compile/package-verified; owner Build #154 CI compile/package and artifact bytecode inspection passed; the owner later confirmed the Player release anchor and throw work in-game.


### Build #117 compile/package verification

**SUCCESS** on code commit `97a0bf919f0d3b2c2f78c8851d37e5911950c675`; GitHub Actions [Build #117](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46520140357), artifact ID `15427845436`.

- Artifact ZIP SHA-256: `ad9b3835a1fba03ad39bc60689282314dac3cd5a5a6afcd8fe59a181d935162e`
- Mod JAR SHA-256: `e5e80a293f08cab02f7e7cc601e0bcd60e890b56646cffb8d3f9d1223666b973`
- Sources JAR SHA-256: `cb31b2e84a316792b1f8d24730ce5882827682be9a773a95f506c6faa1ec724f`

The downloaded ZIP and both JARs were inspected. The Sources JAR contains torso-height targeting, terminal OBB contact capture, target-push exclusion, shared model-scaled lift, outward-flight collision filtering, smoothed base yaw and cached culling bounds. Compile/package success is not Minecraft runtime approval.


## 39. Build #124 — terminal anchor, reach budget, ServerPlayer movement and yaw controller

The terminal wrap remains three actual XPBD links, model segment indices 7–9. Counted from the tip, segment 9 is the first link, segment 8 the second, and segment 7 the third. Segment 7 is now the target-supporting link. The controller obtains its current world-space midpoint from nodes 7 and 8, projects the target AABB support surface along the inward horizontal direction, and places the target center at that support point. The target feet therefore follow the physical segment-7 pose. Segments 8 and 9 complete the triangle around it.

The old target lift request was a displacement cap and did not account for starting elevation. Build #124 derives an absolute maximum final feet Y from the root, the horizontal root-to-target-center distance, and only the first seven rest lengths. For Small (scale 0.5), the nominal root-relative cap is 10 blocks. Usable reach is `0.95 × sum(restLength[0..6])`; horizontal distance consumes part of this reach budget, and half target height is subtracted to convert the allowed center height to feet height. Requested lift is the positive difference between that maximum feet Y and the original target feet Y. Big scales the nominal vertical cap by its model-scale ratio. If the target is already at/above the cap or horizontal distance leaves no vertical reach, requested lift is zero.

During LIFTING the triangle's solver goal uses the stored initial capture AABB translated by the smooth lift offset. Reusing the live moved target AABB would add the old target displacement again and could create positive feedback. The actual target position is then derived from the current segment-7 support midpoint. The 24-tick smooth-step and 0.65-block-per-tick capture manager clamp remain in force.

For Players, `ServerPlayerCaptureMixin` issues one ordinary `Entity.move(MoverType.PLAYER, Vec3.ZERO)` call at the end of each captured ServerPlayer entity tick. The existing Entity.move substitution redirects that call through the same capture manager used by Mobs. This is intended to provide a movement opportunity even when a stationary Player has not sent a changing position packet. It is not a teleport or passenger. Runtime testing must verify the Player's client-visible position and confirm that `ServerGamePacketListenerImpl` does not reconcile it back to an older client position.

Root yaw now follows a proportional wrapped-angle rule: clamp target-angle error to ±30 degrees, then apply 0.36 of that error per tick. The idle sweep remains 0.12 degrees per tick. The inspiration is the decompiled `SmoothBodyRotationControl` from `ancient_nature-0.1.1.jar`; the dependency itself is not added to this mod.

Implementation and test matrix: `TEST_REPORT_024_TERMINAL_ANCHOR_SAFE_LIFT_PLAYER_MOVEMENT_AND_ROTATION.md`. Build #124 compile/package succeeds, but runtime acceptance remains pending.

## 40. Build #138 — vertical terminal constraint and Player passenger synchronization

The final three chain links are guided into a vertical triangle during capture. Segment 7 is the lower support bar under the target, segment 8 runs from one end to the upper apex, and segment 9 returns to the other end. The apex offset and vertical height are derived from the three rest lengths. `getTerminalAttachmentWorldPosition` reads the actual world-space midpoint of nodes 7 and 8, adds half the target height and a small clearance; the brain subtracts half target height to obtain the target feet position. During wrapping/lift the stored initial capture bounds plus planned smooth lift offset remain the solver reference. The terminal bend constraints are softened as wrap progresses; distance constraints still preserve the three link lengths.

Captured Players use the existing tentacle entity as a hidden passenger transport. `CAPTURE_PASSENGER_ANCHOR` is synchronized as a CompoundTag with double-precision world X/Y/Z and represents the Player entity's feet position. In Minecraft 1.21.1, passenger positioning subtracts the passenger's vehicle-attachment vector from the vehicle's passenger-riding position. Accordingly, `TentacleEntity.getPassengerRidingPosition` returns the desired feet anchor plus `passenger.getVehicleAttachmentPoint(this)`; the final Player entity position is then exactly the segment-7 anchor. The capture manager updates this anchor as the requested feet position changes. The ServerPlayer movement bridge skips already-mounted Players and remains a fallback only for captured Players who are not passengers.

`PlayerCapturePoseMixin` injects at the head of `PlayerModel.setupAnim`. The vanilla `LivingEntityRenderer` has already set `EntityModel.riding` from the passenger relationship before invoking model animation. The Mixin clears that flag for any Player whose vehicle is a `TentacleEntity`, before the inherited HumanoidModel applies its sitting limb pose. It intentionally does not depend on the capture-lock data arriving in the same client tick as the passenger packet. `EntityPlayerCollisionMixin` blocks manual dismount while the synchronized capture lock is active and excludes a Player riding a `TentacleEntity` from both virtual OBB collider injection and the post-move SAT ejection pass. That passenger must be allowed to overlap the real support link; the OBBs remain active for all other Players. Capture release clears the lock before the intentional `stopRiding` call. No visible Armor Stand, extra seat entity or user-facing Shift hint exists.

The root is stationary. Target-facing yaw follows the Ancient Nature stationary-body behavior: wrap and clamp the difference to ±30 degrees, apply 0.08 of that difference per tick. The idle sweep remains 0.12 degrees per tick, and capture/release states lock yaw.

See `TEST_REPORT_025_VERTICAL_SUPPORT_TRIANGLE_PLAYER_ANCHOR_AND_STATIONARY_YAW.md`. Actions run #138 passed compile/package; runtime verification is still the owner's test.

## 41. Build #150 — passenger position contract, Player pose/crouch and terminal flex

The passenger feet anchor is world-space and synchronized as double-precision X/Y/Z. Minecraft 1.21.1's passenger update first obtains `vehicle.getPassengerRidingPosition(passenger)`, then subtracts `passenger.getVehicleAttachmentPoint(vehicle)` before applying the final passenger position. `TentacleEntity.getPassengerRidingPosition` returns `captureAnchor + passenger.getVehicleAttachmentPoint(this)`; the vanilla subtraction therefore leaves the Player exactly at the segment-7 feet anchor. Dismount location remains the world anchor itself.

The client renderer sets `EntityModel.riding` from `Player.hasVehicle()` before calling the model animation. `PlayerCapturePoseMixin` injects at the head of `PlayerModel.setupAnim` and clears that flag for Players riding a `TentacleEntity` before the inherited Biped/Humanoid pose applies its sitting arm/leg transforms. This no longer depends on the capture-lock SynchedData arriving in the same client tick as the passenger relation.

While the Player is riding a capture-locked tentacle, `EntityPlayerCollisionMixin` blocks shift-key-down, crouch queries and `Pose.CROUCHING`, and the capture manager resets the Player to `Pose.STANDING` on grab. The existing `stopRiding` lock still prevents manual dismount and is cleared before normal release. The Player is also excluded from that same tentacle's virtual OBB colliders and SAT ejection pass; other Players retain all 42 OBB collision shapes and normal block collision remains active.

For the terminal chain, bend constraint indices 7 and 8 receive strong progressive compliance up to 8.0 while wrapping; transition constraint index 6 receives a smaller 0.35 maximum. Distance constraints are unchanged. The wrap muscle target strength is 2.8 and the closure phase is 42 ticks. The 3-link target geometry continues to derive from actual rest lengths and uses segment 7 as support.

The target selection/visibility/pathfinding layers were not reworked in Build #150. Owner feedback that capture felt less responsive remains a separate runtime evaluation. Exact implementation and test matrix: `TEST_REPORT_027_PASSENGER_POSE_ANCHOR_AND_OBB_SELF_COLLISION.md`. Build #150 passed compilation and packaging; Minecraft runtime approval is pending.


## 42. PlayerModel.setupAnim Mixin descriptor

A Mixin targeting `PlayerModel.setupAnim` must declare the target method's runtime first-argument descriptor as `LivingEntity`, even though the handler only applies its behavior to a `Player`. Narrow inside the handler with `instanceof Player`. Declaring the handler parameter as `Player` causes a runtime `InvalidInjectionException` because the target descriptor is `(LivingEntity;FFFFF)V`. This is a runtime contract that the standard compile/package task does not establish. Keep the HEAD injection and direct-name `remap = false` convention used by this project. See `TEST_REPORT_028_PLAYER_POSE_MIXIN_DESCRIPTOR_FIX.md`.


Build #151 passed compilation and packaging on code commit `365a1e4644b120fd456e443d1c8cdd7f389c6804`; Actions run [46660524612](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46660524612), artifact ID `15494666643`. The downloaded Sources JAR and compiled handler descriptor were inspected. Minecraft runtime application still requires an owner launch. See `TEST_REPORT_028_PLAYER_POSE_MIXIN_DESCRIPTOR_FIX.md`.


## 43. Player passenger release synchronization

The Player's `stopRiding` guard must be server-only. The logical server owns the capture claim and rejects voluntary dismount while `CAPTURE_PASSENGER_LOCK` is true. The client must accept the authoritative passenger-list update sent by the server: its synchronized lock can still be true for a short interval when that packet is processed. Cancelling `stopRiding` on the client can leave the local Player attached to the released tentacle and frozen at the last anchor. Shift-key and crouch suppression remain active on both sides, while `Entity.stopRiding` is cancelled only on the logical server. The source-level reasoning and runtime checklist are in `TEST_REPORT_029_CLIENT_PASSENGER_RELEASE_FIX.md`.


Build #152 passed compilation and packaging: GitHub Actions Build #152: **SUCCESS** on code commit `87d96401322ac2dae3a41b4e69f446dbf6858f16`; run [46680096815](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46680096815), artifact ID `15504338365`. Artifact ZIP SHA-256: `fe60f49651b0053f487cc476700433af12abf3086d09ac6aa3e2e756b92667fc`; Mod JAR SHA-256: `2e6c8e4a5e52ac1a9e1cc8da347b557427bb9701261010c9fa8e8f0698d979ea`; Sources JAR SHA-256: `89678ce840d026b5fcf5887b76d2a684e02c1cc9700293264645ffea04370dea`. The artifact ZIP was downloaded, extracted and inspected. The Sources JAR confirms the stopRiding guard is conditioned on `!entity.level().isClientSide`; `javap` confirms compiled bytecode exits immediately on the logical client before evaluating the synchronized capture lock. The existing server release path (remove capture claim, clear lock, stop riding, apply throw velocity) is unchanged. The JAR retains the registered `EntityPlayerCollisionMixin` and corrected Player pose Mixin. This verifies compilation, packaging and artifact contents only; passenger packet ordering and post-release movement still require owner runtime testing.


## 44. Player release collision grace

On release, the Player stops being a passenger of its holder and would otherwise immediately re-enter that holder's virtual segment OBB/AABB collision path. To prevent the departing Player from being clipped onto the upper face of a segment at the exact release point, the holder synchronizes a Player UUID plus an expiration game tick for a short release-only grace. The server sets this before clearing the capture lock and calling `stopRiding`; the client `stopRiding` hook arms its local copy before detaching from the holder, covering the packet-order window. While active, only the releasing Player's collision with that holder is skipped in both `collectColliders` and post-move SAT correction. World-block collision and other tentacles remain active. The current duration is 12 game ticks. The anchor and throw velocity are unchanged. See `TEST_REPORT_030_RELEASE_AABB_SNAP_GRACE.md`.


Build #153 compile/package and bytecode verification: **SUCCESS**. See `TEST_REPORT_030_RELEASE_AABB_SNAP_GRACE.md` for the run, artifact identifiers, hashes, confirmed collision call sites and owner runtime checklist. The implementation does not globally disable collision and does not change the release anchor or impulse. Runtime approval remains pending.


## 45. Player dismount anchor must survive passenger-list removal

Minecraft 1.21.1 invokes the vehicle's dismount-location callback after `LivingEntity.stopRiding()` has called `super.stopRiding()` and removed the Player from the vehicle's passenger list. Therefore a vehicle override must not require `hasPassenger(passenger)` while calculating that final dismount location. The previous Kraken check fell through to vanilla's default `(entity X, root AABB maxY, entity Z)`, which placed a released Player at the top of the 20-block root Entity envelope. `TentacleEntity` now returns the stored world-space segment-7 feet anchor for Player dismount callbacks regardless of the already-updated passenger list.

The root Entity AABB stays at its registered dimensions and remains a broad-phase/indexing envelope. It is not the tentacle's physical collider: the root entity is `noPhysics`, non-pushable and not ordinarily collidable. Segment interaction remains the 42 model-derived OBB rig. Do not shrink the root dimensions to work around a dismount callback bug.

For the owning `ServerPlayer`, release now sends `ClientboundSetEntityMotionPacket` directly through the player's connection after detachment and server velocity assignment. `hurtMarked`/`hasImpulse` remain set for normal tracking-client synchronization. This avoids relying on the entity tracker to deliver an entity's own motion packet back to its controlling player. See `TEST_REPORT_031_DISMOUNT_ANCHOR_AND_PLAYER_VELOCITY_SYNC.md`; runtime approval remains pending.


## 46. Model-pose-derived capture hand-off and whip release

The hand-off uses the existing SegmentPose/XPBD node state rather than a separate keyframe or extra entity. TentacleSimulation.getSegmentMidpointWorldPosition returns the current world-space center of a real model link. While WRAPPING, TentacleBrain builds a cubic path from the initial target feet position through segment 9 and segment 8 midpoint positions to getTerminalAttachmentFeetPosition on segment 7. The existing wrap progress controls both target transfer and the actual triangle spring closure. The Player's synchronized passenger anchor and the Mob's capture-manager destination consume the same world-space path. The controller waits for a small segment-7 proximity tolerance after the nominal 42 ticks; a 16-tick settle timeout releases in place instead of forcing a position snap.

WINDUP now translates the simulation's wrap AABB by the same backward offset used for the target anchor. THROWING translates both forward while wrap progress opens the triangle over ten ticks. Release is synchronized at the eighth forward-stroke tick, when the target's smooth forward path still has substantial velocity and the triangle is already mostly open. recoveryWrapStartProgress preserves the actual remaining opening fraction, so RECOVERING continues uncoiling instead of resetting the triangle to fully closed.

Visible target sensing runs every game tick. observeTarget ignores a duplicate same-tick sample for velocity estimation while still refreshing the latest observed position and dimensions. Position-derived velocity blends with LivingEntity.getDeltaMovement, clamps to the new safe estimate cap and provides a short visible-target lead. Occluded target memory and prediction remain bounded. Build and owner runtime checks must separately verify the curve, Mob response, Player passenger path, throw timing, and collision behavior. The Build #154 segment-7 dismount anchor and direct ServerPlayer velocity packet are unchanged.


Build #155 compile/package and downloaded artifact/bytecode inspection passed. GitHub Actions Build #155: **SUCCESS** on code commit `795a5d9ca4783bf6bb7a5444974872281d6be610`; run [46715745302](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46715745302), artifact ID `15524860255`. Artifact ZIP SHA-256: `6fc8165611e22fa992a6e4bc2339808e5c07780057e294828acb89d7a9004575`; Mod JAR SHA-256: `0d0fc1a8d4114c6e31e8c72bec966e36013109c79cca626e3c6f624b0675a1b6`; Sources JAR SHA-256: `548909f1560b47d7b05271772554f275fd79146193a24a0001a14aaa34e44642`. The downloaded ZIP, Sources JAR and compiled bytecode were inspected. The artifact contains the model-pose-derived segment 9/8 midpoint hand-off, one-tick sensing, the tick-8 release and the continued-opening recovery progress. This verifies compilation, packaging and artifact contents only; owner runtime approval is pending. Player and Mob runtime behavior remains pending owner testing.


## 47. Build #156 — target-body approach, whip authority and render-bound stability

Target sensing and approach use an inset point at 40% of the target bounding-box height, clamped inside its X/Z footprint. The terminal contact transition still requires intersection with the existing segment 7–9 model OBBs; this avoids hiding a reach/steering defect behind an oversized collision radius.

During WINDUP and THROWING, the brain supplies a moving world-space tip goal derived from the saved tip position and the target's outward throw direction. The pullback is three average model-derived link lengths, and forward follow-through extends 1.5 blocks past the grip. TentacleSimulation raises the per-substep node velocity cap only for active pursuit and whip steering; the original idle constants and ordinary low-speed cap are unchanged.

Capture movement retains its 0.65-block/tick limit outside the whip. During WINDUP/THROWING it may move at up to 1.0 block/tick. On release, the manager queues velocity and applies it at the target's own tick tail: ServerPlayerCaptureMixin handles ServerPlayer and MobCaptureMixin handles ordinary Mob targets. This is intentionally after the Mob's own AI step. A hand-off settle timeout also uses the outward/upward release impulse, not a zero-vector release.

Client sync validates all 11 positions before accepting a snapshot. Culling bounds ignore non-finite OBB AABBs and use a 0.75-block safety margin plus the existing yaw interpolation envelope. The model renderer is not forced visible through walls; ordinary frustum culling remains enabled.

Build/runtime verification and remaining limits: `TEST_REPORT_033_BODY_AIM_DEFERRED_THROW_WHIP_AND_RENDER_CULLING.md`.


Build #157 GitHub Actions compile/package verification: **SUCCESS** on code commit `b5fe76ffe5fd3ae67d8bccbf1a2be04da7a47bc8`; run [46727602533](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46727602533), artifact ID `15532560360`. Artifact ZIP SHA-256: `4922e907614b5e48dd3c1398345853671c83f0eaf75b259373208150101c3911`; Mod JAR SHA-256: `03dba63552aef98664e100f7f9dcdf05ac5439643ddb9b43323b7c0d9d416317`; Sources JAR SHA-256: `c86f1c841312c14074b3ed494c80c72a3c65c08d22e77a62658f4b0f5391f167`. The downloaded artifact was extracted and inspected. The JAR contains the new `MobCaptureMixin` and registers it in `create_kraken.mixins.json`; `javap` confirms the deferred impulse helper, body-aim/whip methods and finite sync/culling code are compiled. This establishes compile/package and artifact contents only. Player/Mob runtime behavior and Mixin application remain pending owner testing.

## Navigation request lifecycle and server-thread budget (Build #199)

The route planner is split into three explicit stages. This is an implementation contract, not an optional optimization:

1. **Request creation on the server thread.** `TentacleBrain` creates a cancellable `PathRequest` or `EntityPathRequest`. A narrow direct-route preflight is limited to 4,096 cells / 1.5 ms. A clear direct segment returns immediately; a blocked segment starts one full search snapshot.
2. **Incremental collision snapshot on the server thread.** `PathQueryBuilder` and `SegmentCollisionRig.PathCollisionSnapshotBuilder` read block states, VoxelShapes, peer-arm BODY OBBs and Sable plot geometry in bounded slices (currently 1,024 block positions / 0.75 ms per entity tick). Candidate Sable `Pose3dc` values are copied to `Pose3d` at request creation and reused through all slices.
3. **CPU-only A* on the bounded worker.** Once the query is complete, its indexes are transferred to the single background worker. The worker may read the completed indexes and perform geometry/A* calculations; it may not access Level, Entity, ServerSubLevel, live TentacleEntity state, or any Minecraft/Sable world API. The executor has one worker and a fixed 16-request queue. Queue rejection leaves the request pending for a later tick; it must never run A* on the caller thread.

Pursuit, blocked retreat replanning and extraction route selection all use request objects. Requests are cancelled when their target/navigation/capture context is replaced. An old result must not be applied after cancellation.

The route search retains its established 0.5-block 3D grid, 26 neighbors, 8-block margin, 4,096 expansion cap, 96,000-cell snapshot cap, 16,384 collision-shape cap and 512 peer BODY OBB cap. Model-derived clearance and maximum chain reach are not reduced to make the benchmark look better. Local segment/space/throw checks are synchronous only under a 4,096-cell / 1.5-ms budget and fail closed when the snapshot cannot finish. The legacy public Sable snapshot helper obeys the same inline cap.

Completed snapshot maps are handed off by ownership and treated as immutable. Do not copy an entire collision map at completion on the server thread, and do not mutate an index after handing it to the worker.

The direct-route preflight and full A* request share the same collision semantics. A blocked preflight may do a bounded narrow scan before the full search scan; it must not trigger another unbounded/full-volume scan before A*. Once the full snapshot exists, the direct test, A* edge/node tests and path smoothing reuse it.

Diagnostics distinguish request wall-clock latency (`requestElapsedMicros`, including snapshot slices and queue time) from actual worker CPU time (`workerMicros`). Snapshot cells/ticks, expansions and edge checks are recorded separately. Request latency alone is not an MSPT measurement.

Mandatory rules, exact numeric budgets and the future in-game acceptance matrix: `PATHFINDING_BUDGET_AND_SERVER_TICK_CONTRACT.md`. Implementation evidence and verification boundary: `TEST_REPORT_064_ASYNC_BOUNDED_CHASE_PATHFINDING.md`.


## Build #203 — restored pre-Build185 movement-speed profile

The current movement caps in TentacleSimulation.integrate() are intentionally **per physics substep**, not per game tick:

- high steering (steeringStrength >= 0.5): 0.18 of the current node's rest-link length per substep;
- medium steering (steeringStrength >= 0.1): 0.11;
- passive/low steering: 0.075.

Do not divide these factors by the four solver substeps. Build #185 made that change while reinterpreting the limits as per-game-tick budgets, which produced a major movement-speed regression. Build #203 restores the pre-Build185 caps while retaining four substeps, ten solver iterations and the rebaseRootRotation() root-frame continuity fix. This is a movement tuning contract, independent of the Build #202 asynchronous pathfinding budget. Any further motion-system redesign must be based on the owner's forthcoming description of the intended fundamental movement mechanics, not folded into pathfinding optimization.