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


## 37. Fast procedural capture, lift and release

Build #104 supersedes the Build #101 motor/capture implementation details in section 36.

### Pursuit motor

The cooperative Kraken mind now thinks every 2 ticks. Local target observation also runs every 2 ticks, estimated target speed is capped at 0.55 blocks/tick, and target-driven muscle gain is 0.16. The requested goal is rate-limited to 0.36 average chain-link lengths per tick. The XPBD node step cap is 0.075 rest-link lengths per substep, with air damping 0.86 and water damping 0.84. The intent is fast interception with rapid velocity decay, not a high-speed uncontrolled idle wave.

### Four-link enclosure

On near-surface tip contact, TentacleCaptureManager claims the target immediately. TentacleSimulation applies a spring goal to nodes 6–10 (four links), tracing 360 degrees around the target AABB. Coil radius is derived from those links' rest lengths and target horizontal size; a limited vertical pitch distributes the loop over the body. Target movement is constrained at the same time, so the target cannot simply outrun the closing chain.

### Entity movement

A capture stores a desired target position. A server-side ModifyVariable injection on Entity.move supplies a capped displacement toward that desired position. Vanilla block clipping remains active. Captured target movement bypasses the tentacle's own virtual block-like collider insertion and SAT ejection so that the restraint is not immediately pushed out of its own coil. This is actual movement through the entity collision path; it is not a passenger mount or teleport.

### Lift / wind-up / throw

After the 18-tick coil closure:
- lift the target for 12 ticks by at least 1.8 blocks (or 1.1 × target height);
- hold for 4–8 ticks;
- draw back over 8 ticks, at least 1.2 blocks (or 0.75 average link lengths);
- move forward through a 10-tick release arc, then release with 2.25 horizontal and 0.78 upward velocity plus a small capped measured tip-velocity component;
- uncoil over 16 recovery ticks.

The launch is tuned for approximately 20 blocks in ordinary open-air conditions. It is an impulse/velocity transfer and the actual range varies with target movement, drag and obstacles.

The capture manager remains a non-persistent in-memory prototype. Runtime tests must verify Mixin application, server/client prediction, collision against blocks, target death/disconnect, removal and moving SubLevels. Build #104 verifies compile and packaging only.

See docs/create-kraken/TEST_REPORT_022_FAST_WRAP_LIFT_BACKSWING_THROW.md.

## 40. Tight wrap geometry and sustained throw trajectory

Build #106 supersedes the wrap and release details in the earlier controlled-capture sections.

### Four-link wrap

The four active links have different rest lengths. The simulation now solves a natural loop radius from those four values and computes each link's chord angle independently. The final node returns to the initial angle, producing a closed polygon. A small sinusoidal vertical pitch returns to its starting height. The natural radius and angle steps are cached once per TentacleSimulation instance. Wrap muscle strength is 2.0 so the links actively close rather than slowly drifting toward the goal.

### Lift and throw

After the 18-tick wrap closure, the target is lifted for 12 ticks by max(2.4 blocks, 1.35 × target height), held for 4–8 ticks, drawn behind the tentacle for 10 ticks by max(2.4 blocks, 1.35 × average link length), and snapped forward over 6 ticks.

The launch then lasts 20 ticks. The server enforces 1.25 blocks/tick horizontal movement, 0.98 horizontal drag and 0.08 gravity. The theoretical unblocked horizontal displacement is about 20.8 blocks. This is not a fixed destination: each step is passed through Entity.move and vanilla block collision clipping. If an axis is blocked, the component on that axis is cancelled. The tentacle's own virtual player colliders are ignored during the throw so the released target is not pushed back into the wrap.

Build #106 compile/package verification passed. Runtime quality, client correction, world collision and moving SubLevel behavior still require owner testing. See TEST_REPORT_023_TIGHT_WRAP_AND_SUSTAINED_THROW.md.

## 42. Three-segment terminal grip and whole-arm swing

Build #107 replaces the four-link wrap geometry in the previous section.

The model's terminal links map from the owner numbering as follows: owner link 3 is model index 7 (`segment_07`), link 2 is index 8 (`segment_08`), and link 1 is index 9 (`segment_9_tip`). Only indices 7–9 are wrap-controlled. Nodes 7–10 form a three-sided loop using each link's own rest length; link 3 forms the anchor/contact side while links 2 and 1 close around the player's other sides.

The proximal chain (indices 0–6) now receives a shared world-space pose offset from TentacleBrain. At wrap completion the simulation snapshots its current pose. The motor distributes lift/back-swing/forward-snap offsets quadratically over nodes 1–6 while keeping the root pinned. The XPBD solver continues to own the actual chain positions and collisions.

The pose timeline is lift 12 ticks, hold 4–8, back-swing 10, forward snap 6, recovery 16. The sustained 20-tick server launch from Build #106 remains active. See `TEST_REPORT_024_THREE_LINK_TRIANGULAR_GRIP_AND_WHOLE_ARM_SWING.md`.

This code passed Build #107 compile/package verification but has not yet received owner runtime approval.

## 43. Player-specific capture anchoring and strict triangular grip

Build #110 changes only the Player transport path. Mobs continue to use the pre-existing desired-position movement path. A captured Player becomes a passenger of the TentacleEntity for the grip and 20-tick throw period. The manager supplies a desired world position. Server-side positionRider moves the Player through Entity.move, so normal world collision clipping still applies. The desired position is synchronized through the tentacle's existing chain-state CompoundTag and is applied by the client-side passenger callback. The player is dismounted on release, completed throw, capture cancellation or tentacle removal.

This is intended to resolve the difference between Mob AI movement and Player client/server movement packets. It is code-path reasoning, not a claim of runtime success until the owner tests it.

The final three links are model indices 7–9: segment_07 is the anchor side, segment_08 and segment_9_tip close the other sides. Their individual rest lengths define the natural radius and per-link chord-angle increments; the three angles close at 360 degrees. Terminal bend constraints are softened during wrapping, while distance constraints keep the link lengths. The proximal seven links remain the supporting arm.

Build #110 compile/package success is recorded in TEST_REPORT_025_PLAYER_PASSENGER_FIX_AND_CLOSED_TRIANGLE.md. Minecraft runtime acceptance is still pending.

## 44. Non-passenger capture anchored to segment_07

Build #111 supersedes the Player passenger workaround in section 43. Capture never mounts a Player on the TentacleEntity.

The capture manager stores the desired world position and controls ordinary LivingEntity movement. For Players, a logical-server `PlayerTickEvent.Post` handler runs one controlled `Player.move` after normal player input/movement, retaining vanilla block collision clipping. The Entity Mixin suppresses Player movement outside this controlled post-tick call. The resulting position is synchronized to the client. The target is not attached as a vehicle passenger and no `positionRider` transform exists.

The desired position is computed from the live midpoint of chain link 7 / model `segment_07`, with the target's AABB support radius offset inward so the body is held against that link. The simulation updates the target anchor after the XPBD solver has advanced the chain. The final links 8 and 9 continue to close the terminal triangle around the target.

Lift, hold, wind-up and forward snap now move the complete chain pose through its spring motor, including nodes 7–10. The target follows the segment_07 anchor while the chain pulls it backward and then drives it forward. Release velocity uses measured segment_07 velocity plus the intentional forward launch. This does not prove runtime alignment; in-game validation remains required.

Idle muscle drive was increased and the low-frequency traveling wave was widened/re-timed so it produces visible continuous motion under the existing damping. Capture still reduces idle drive, and recovery restores it. No recorded animation clip or direct node-position overwrite was introduced.


### Player movement gate correction

The Player `Entity.move` hook now has two explicit paths: ordinary/client-driven Player movement is suppressed while the target is controlled; only the scoped call made by `TentacleCaptureManager.movePlayer` is allowed through to `movementForMove`. The manager applies the desired segment_07 displacement once, then runs the same post-move capture/throw bookkeeping. This prevents both player input escape and a zero-displacement post-tick call.


### Build #112 verification

Build #112 compile/package verification: **SUCCESS** on code commit `bfd7e6d21fc3af18ac2e1ec74923d69f9d331c40`, GitHub Actions run [46496759508](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46496759508), artifact ID `15413693448`. Artifact ZIP SHA-256: `c9407962b4d1a8945183da43a9af651d919e24275579fd7b1010a2c5634ce19b`; mod JAR SHA-256: `f3a2ebb7b3da7dfe788e317a7168a6cf7e0cbaa5181fea40ee3351c43d256c00`; Sources JAR SHA-256: `fbc70077528e8af4b986da5871e17f4dabf0cfc482af7356fa31818aa11b545d`. The downloaded ZIP and JAR contents were inspected. This verifies compilation and packaging only. Owner runtime testing remains pending.


## 45. Adaptive downward pursuit and reachable target selection

Build #113 addresses the owner report that Build #112's increased idle muscle prevented the chain from lowering toward targets and that the mind could cling to a distant valid target while ignoring a nearer creature.

### Lowering while pursuing

- The stronger procedural idle drive remains unchanged when no target is assigned, preserving the visible resting wave.
- While the brain supplies active target steering, idle restoration toward the upright rest pose is scaled to 12%. This lets the same XPBD chain bend downward or sideways toward the target instead of continuously fighting the pursuit motor.
- When navigation is genuinely blocked, target steering returns to zero and the idle baseline remains available while the brain retries its local route. Capture phases retain their existing wrap/capture idle attenuation.

### Reach-based target scoring

- Candidate queries are centered around the tentacle root rather than the unusually tall vanilla entity AABB.
- A target's root-facing surface point determines the main distance score. Targets outside 90% of physical chain reach are discarded, leaving bend/solver margin instead of chasing the theoretical fully-stretched limit.
- Score = root-to-target-surface distance + 0.20 × tip-to-near-surface distance + a quadratic near-limit reach penalty + small movement/memory penalties.
- The tip still must have a clear block-collision ray to newly acquired targets; existing local obstacle waypoint navigation remains responsible for moving around a visible obstruction. Hidden targets still use only the existing short memory for the current assignment.

### Re-evaluated cooperative assignments

- KrakenMind now evaluates current and newly observed target pairs every two ticks instead of reserving every still-valid current target unconditionally.
- It sorts all available tentacle/target pairs and greedily assigns one target per tentacle and one tentacle per target in the owner group.
- A modest current-target retention bonus (0.55 average link length) prevents rapid oscillation. A materially closer/reachable target can still replace a current distant target.
- Targets already captured or in the throw-control window remain locked to their current tentacle.

### Verification boundary

GitHub Actions compile/package verification is pending. Owner runtime testing must check downward and sideward pursuit, a closer Mob entering after a distant target was assigned, stable target retention when distances are similar, no target duplication across tentacles, route retry when blocked, and unchanged idle when no target is present. CI success will not count as runtime approval.


### Build #113 verification

Build #113 compile/package verification: **SUCCESS** on commit `3c392ab8f6a3932daf6440a26f85fa5736e9266e`, GitHub Actions run [46499082078](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46499082078), artifact ID `15416405855`. ZIP SHA-256: `ebd9b6ba4d2b78345f6ce983a43c38992dd57a6ccc74fa5b22812a6b160980e2`; mod JAR SHA-256: `5ff8c25250097058e8e730963074334f7ddc92f7795f54b6bba13d2128c0e41f`; Sources JAR SHA-256: `11591215a7cbb1f39f40daf12138ef5d2b9e9a3175cab8f317803f8bf74ce330`. The ZIP was downloaded and inspected; both JARs contain the expected updated brain, mind and simulation classes. This verifies compilation and packaging only. Owner runtime testing remains pending.


## 47. Build #114 — terminal-contact capture, player movement correction and impulse throw

Build #114 supersedes the Build #113 approach-to-capture contact trigger and the earlier scripted throw movement controller. KrakenMind's adaptive target scoring is unchanged.

### Capture by the actual terminal OBBs

The old tip-distance threshold was too strict for a chain whose target could be repelled by the contact solver. The currently assigned target is now excluded from entity repulsion, while other entities retain normal contact response. A dedicated contact query checks transformed OBBs for the final three model segments (indices 7–9) against the target AABB with a size-scaled margin. Contact at those three segments starts WRAPPING immediately. The query works for Players and Mobs and does not require positive-volume overlap in the general collision snapshot.

### Player synchronization

Player capture now directly moves the Player toward the live segment_07 anchor via collision-aware `Player.move`. The explicit movement context lets that controller displacement pass through the Entity Mixin; ordinary movement remains suppressed while captured. The prior same-tick movement deduplication conflict is removed from the Player path. Position correction packets are limited to once every four ticks instead of every tick, avoiding repeated teleport-ack traffic.

### Impulse-only release

The fixed-duration `THROWN` controller is removed. At the end of the six-tick forward arm snap, capture is released and a single launch velocity is applied: horizontal 2.05 blocks/tick outward, vertical 0.90, plus a capped measured segment_07 velocity contribution. ServerPlayer receives a motion packet. After release, Create: Kraken no longer substitutes movement vectors; vanilla entity physics, gravity, air drag and block collision determine the actual flight.

The backward wind-up and forward chain snap remain driven by the procedural arm-pose spring in the XPBD simulation. The release velocity is the launch at the end of that motion, not an animated target path.

See `docs/create-kraken/TEST_REPORT_028_CONTACT_CAPTURE_PLAYER_SYNC_AND_IMPULSE_THROW.md`. Build #114 is not runtime-approved until the owner verifies contact capture for both Mobs and Players, responsive Player synchronization, and a free impulse-driven throw.


### Build #115 compile/package verification

**SUCCESS** on code commit `503fe7b26830ef533efb6b8070592948f06186cb`; GitHub Actions [Build #115](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46506603813), artifact ID `15419949320`.

- Artifact ZIP SHA-256: `077ce96367cad59b864ae8d6b7af4f4dfc033582a0db52486552da9924421da4`
- Mod JAR SHA-256: `bafd1230313831ae57e49d5e04f150607e5c3832241cd17a5f170220be87c6b2`
- Sources JAR SHA-256: `3ab50e6717fecdbeb8e71493cc3924ee25cb7bb06f04b4d356aa2f06a81b82cf`

The downloaded ZIP and both JARs were inspected. Compiled classes include the updated capture manager, brain, entity, collision rig and player movement Mixin. The Sources JAR confirms the `THROWN` trajectory controller is absent, terminal OBB contact triggers wrapping, Player movement corrections are throttled to one per four ticks, and release applies a single velocity plus a ServerPlayer motion packet. Build #114's initial compile attempt failed only because the new rig import was missing; Build #115 includes that correction and passed. This verifies compilation and packaging only. Owner runtime acceptance remains pending.
