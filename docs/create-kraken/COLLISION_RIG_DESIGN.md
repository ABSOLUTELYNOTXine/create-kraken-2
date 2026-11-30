# Create: Kraken — Segment Collision Rig

Статус: архитектурное решение для следующего этапа после успешного визуального прототипа одного щупальца. Это спецификация целевого устройства системы, не утверждение, что коллизии уже реализованы.

## 1. Название подхода

Рабочее название системы: **Segment Collision Rig**.

Технически это сочетание двух распространённых идей:

- **Skeletal / bone-attached hitboxes** — коллайдеры, привязанные к отдельным сегментам (или костям) анимируемой модели.
- **Compound collider** — одна логическая система коллизии, собранная из нескольких простых физических форм.

Для Create: Kraken точнее всего описывает подход название **segment-attached compound collision rig**: у каждого сегмента щупальца есть собственная группа коллайдеров, а сама группа содержит одну или несколько форм, привязанных к трансформации этого сегмента.

Это не отдельные Minecraft-сущности и не один гигантский хитбокс на всё щупальце.

## 2. Подтверждённое решение владельца

Владелец хочет, чтобы:

1. Каждый визуальный сегмент щупальца имел собственный хитбокс.
2. Каждый сегмент мог владеть не одной, а группой хитбоксов/сенсоров для разных задач.
3. Группа следовала за своим сегментом, а не искала его положение отдельно.
4. Положение коллизии соответствовало процедурной позе сегмента.
5. Та же архитектура масштабировалась с одного щупальца на восемь.

Таким образом, десять Blockbench-групп текущей модели образуют десять логических segment collider groups. Вложенная иерархия сегмент-к-сегменту не требуется: текущие десять соседних групп под `tentacle_root` остаются без изменений.

## 3. Главный инвариант: одна поза для модели и коллизии

Renderer и collision system не должны независимо вычислять вращение сегмента.

Текущий прототип хранит одиннадцать узлов цепи. Для каждого из десяти сегментов из соседних узлов можно получить:

- начальную точку сегмента;
- конечную точку сегмента;
- направление сегмента;
- вращение от rest direction к текущему направлению;
- локальное положение относительно опорной точки щупальца.

Общий неизменяемый `SegmentPose` уже реализован. Он содержит локальные start/end точки и rotation для одного сегмента. `TentacleRenderer` использует эту структуру при отображении модели.

`SegmentCollisionRig` строит общие серверно-безопасные формы для всех 42 частей, а renderer рисует те же локальные bounds относительно Pivot группы сегмента. При отображении к ним применяется та же последовательность start translation и segment rotation, что и к самой модели.

Таким образом, renderer, server-side overlap queries и debug visualization используют один набор геометрии и общий `SegmentPose`. Проверки против статических Minecraft block collision shapes и entity AABBs реализованы. Entity-контакты теперь корректируют мягкую цепь и прикладывают импульс к игрокам и pushable entities. Контакты с корабельными block shapes читаются из SubLevel plot storage и прикладывают импульс через соответствующий `RigidBodyHandle`. Runtime-поведение этих новых контактов ещё не проверено в Minecraft.

Целевой поток данных:

```text
TentacleSimulation
  └── SegmentPose[0..9]
        ├── TentacleRenderer
        │     └── Blockbench segment geometry
        └── SegmentCollisionRig
              └── SegmentColliderGroup[0..9]
                    ├── primary body collider
                    ├── optional secondary colliders
                    └── optional interaction sensors
```

Если в будущем основание щупальца будет прикреплено к физическому SubLevel, мировая поза должна вычисляться отдельной композицией:

`SubLevel pose × tentacle local pose × segment pose × collider local pose`.

Нельзя смешивать world, entity-local и SubLevel-local координаты или хранить локальные координаты так, будто они являются мировыми.

## 4. Группы коллайдеров сегмента

Для каждого сегмента существует `SegmentHitboxGroup`. У группы есть индекс и имя Blockbench-группы, а также список принадлежащих ей `AccurateHitbox` parts.

### Фактическая схема текущей модели

Один Blockbench cube превращается в один box hitbox part:
- локальный минимум = `cube.from - segment.pivot`;
- локальный максимум = `cube.to - segment.pivot`;
- все координаты хранятся в модельных пикселях;
- при отображении на hitbox применяется тот же SegmentPose, что и на видимую геометрию.

У текущей модели:
- 10 сегментных групп;
- 42 cube elements;
- 10 основных BODY parts (первый cube каждой группы);
- 32 дополнительных DETAIL parts;
- 42 hitbox parts всего.

Это и есть текущая трактовка **accurate hitbox**: геометрия hitbox повторяет каждый отдельный куб исходной модели, а не приближает весь сегмент одной капсулой. Коллизия одного куба остаётся одной коробчатой формой, не отдельным Minecraft Entity и не отдельным rigid body.

### Будущие независимые каналы

Группы смогут позднее содержать дополнительные формы или логические каналы для разных игровых задач:

**BODY_CONTACT** — физический контакт с миром или кораблём.

**HURTBOX** — область, по которой можно попасть и повредить сегмент.

**INTERACTION_SENSOR** — обнаружение близких объектов или игроков без самостоятельного физического воздействия.

**SUCKER_SENSOR** — локальные сенсоры для присосок и точек контакта.

**ATTACK_HITBOX** — включаемая поведением атакующая форма.

Реализованы геометрия 42 model-part OBB, F3+B debug preview и серверные collision queries. Физический отклик включает статические блоки, игроков/pushable entities и физические SubLevel-корабли. Damage, severing, захват и игровые атаки пока не реализованы.

## 5. Точность формы: сегмент и его дочерние формы

В текущем прототипе **1:1** означает, что каждый Blockbench cube element превращается в отдельный hitbox box с теми же локальными границами `from/to`. Каждый такой part прикреплён к группе своего сегмента и следует за её SegmentPose.

Это не создаёт отдельное физическое тело или Minecraft Entity на каждый куб. Это логические box shapes, сгруппированные по сегментам.

Поскольку сегмент поворачивается процедурно, локальная коробка в мире становится oriented box (OBB). Для текущей модели элементы не имеют собственного дополнительного вращения; если такие элементы появятся позже, парсер должен будет читать и учитывать их rotation/origin отдельно.

Debug preview рисует контуры всех 42 частей:
- зелёным — основной cube каждого сегмента;
- янтарным — дополнительные cube parts.

Это точное соответствие геометрии кубов модели, но ещё не доказанная игровая коллизия. Следующим этапом будут серверные OBB-vs-AABB/shape queries и проверка пересечений.

Не использовать треугольную deformable mesh collision в качестве первого физического решения. Вернуться к ней можно только если реальные тесты покажут, что box shapes недостаточно точны для конкретной механики.

## 6. Одна Minecraft-сущность, много логических форм

Щупальце остаётся одной `TentacleEntity`.

Не создавать десять дополнительных Entity — по одному на сегмент. Логические коллайдеры должны быть обычными объектами/структурами collision rig, принадлежащими сущности.

У Minecraft Entity остаётся общий AABB для broad-phase, дистанций и обычной entity infrastructure. Он не является точным hitbox щупальца и не заменяет segment rig.

Сам `SegmentCollisionRig` отвечает за:
- обновление transforms дочерних форм;
- поиск потенциальных контактов;
- narrow-phase проверку;
- фильтрацию по каналам;
- передачу подтверждённых контактов соответствующей игровой/физической системе.

Нужно отдельно решить, какие столкновения обслуживает Minecraft block/entity collision, а какие — Sable/SubLevel. Не предполагай, что один общий vanilla AABB автоматически превратится в десять физических коллайдеров.

## 7. Не смешивать коллизию, получение урона и сенсоры

BODY_CONTACT, HURTBOX и INTERACTION_SENSOR имеют разные назначения.

- BODY_CONTACT участвует в физическом контакте и не должен автоматически означать получение урона.
- HURTBOX участвует в проверке попаданий по сегменту.
- INTERACTION_SENSOR сообщает о близости цели и не должен сам перемещать цель или создавать физическую силу.
- ATTACK_HITBOX в будущем активируется состоянием поведения и отвечает за атакующее воздействие.

Каждая проверка должна фильтровать цели и не реагировать на собственные части того же щупальца или на другие щупальца того же кракена, если игровое правило явно не разрешает такой контакт.

## 8. Производительность и масштабирование

Восемь щупалец по десять сегментов дают 80 SegmentColliderGroup. Это не равно автоматически 80 физическим rigid bodies: группы содержат логические формы, число которых определяется назначением.

Требования:
- один общий код для каждого экземпляра сегмента;
- фиксированный и измеряемый budget на формы и проверки;
- broad-phase перед узкими collision checks;
- обновление позы один раз на шаг симуляции;
- отсутствие тяжёлых collision queries в render tick;
- не создавать временные Minecraft Entity;
- не опрашивать весь мир каждым сенсором каждый тик;
- отдельно измерить цену одного щупальца и восьми экземпляров.

## 9. Особенности Sable / Aeronautics

В изученных исходниках Aeronautics есть Create `ContraptionColliderMixin`, который изменяет поведение стандартной обработки столкновений Create contraptions с Entity. Это не готовый универсальный сегментный коллайдер и не API, который можно просто передать щупальцу.

В `LaunchedPlungerEntity` из Simulated показаны:
- поиск содержащего SubLevel через `Sable.HELPER`;
- преобразование точек и нормалей через logical/client pose;
- применение физических сил через `ForceTotal` и `RigidBodyHandle`;
- создание/использование `PhysicsConstraintHandle`.

Эти примеры подтверждают важность локальных/мировых координат и дают основу физической интеграции. Текущий контакт с корабельной геометрией использует `ServerSubLevel.getPlot()`: локальный блок преобразуется в storage position через `getPlot().toGlobal()`, состояние читается из родительского `ServerLevel`, а collision shape переводится из SubLevel-local в world space через `logicalPose()`. Контакт прикладывает импульс к кораблю через `ForceTotal.applyImpulseAtPoint()` и `RigidBodyHandle.applyForcesAndReset()`.

Это не готовый универсальный collision API Sable: Kraken сам выполняет broad-phase, OBB-vs-OBB SAT и выбор контактов. Для этой стадии отдельный Mixin в Aeronautics не требуется. Явный член относительной линейной/угловой скорости корабля и continuous collision detection пока не реализованы; поведение на быстро движущемся корабле требует runtime проверки.

## 10. Следующий порядок разработки

### Step 2.1 — единая SegmentPose (реализовано, build passed; runtime recheck pending)

- [x] вынести вычисление ориентации каждого сегмента из Renderer в общий результат TentacleSimulation;
- [x] создать SegmentPose для каждого запрашиваемого сегмента;
- [x] перевести Renderer на потребление SegmentPose;
- [ ] владелец должен подтвердить, что внешний вид и idle не изменились после рефакторинга.

Реализация и результат сборки: `docs/create-kraken/TEST_REPORT_003_SEGMENT_POSE.md`.

### Step 2.2 — per-part hitbox rig (реализовано, build passed; runtime review pending)

- [x] создать десять SegmentHitboxGroup;
- [x] создать один AccurateHitbox на каждый из 42 Blockbench cube elements;
- [x] первый cube каждой группы обозначить BODY, остальные — DETAIL;
- [x] вычислять локальные границы из cube.from/to относительно Segment Pivot;
- [x] использовать общий SegmentPose для renderer и hitbox transform;
- [x] не создавать дополнительные Minecraft Entity или rigid bodies для частей;
- [ ] позже перенести загрузку hitbox geometry в общий server/client доступный слой.

### Step 2.3 — debug visualization (реализовано и визуально принято владельцем)

- [x] показывать контуры 10 групп и всех 42 part boxes;
- [x] привязать видимость custom contours к ванильному флагу `EntityRenderDispatcher.shouldRenderHitBoxes()` (F3+B);
- [x] удалить отдельный K keybind и client tick toggle;
- [x] различать основные BODY и дополнительные DETAIL формы;
- [x] владелец проверил overlay в Minecraft и подтвердил точное совпадение контуров с моделью;
- [x] владелец подтвердил, что контуры правильно следуют за idle без заметного смещения или дрейфа.

Runtime approval is recorded in `TEST_REPORT_004_ACCURATE_HITBOX.md`.

### Step 2.4 — серверные точные проверки пересечений (базовая геометрия реализована, runtime review pending)

- [x] перенести загрузку геометрии в server-safe `SegmentCollisionRig`, не используя `Minecraft.getInstance()`;
- [x] создавать 42 world-space OBB из тех же локальных bounds и `SegmentPose`, что используются debug renderer;
- [x] делать broad-phase поиск кандидатов сущностей, затем точную OBB-vs-AABB проверку по 15 SAT axes;
- [x] получать настоящие block collision `VoxelShape`, разбивать их на AABB-компоненты и выполнять OBB-vs-AABB тест;
- [x] хранить серверный снимок контактов в `TentacleEntity.collisionSnapshot()`;
- [x] предоставить точные overlap/ray-segment запросы через `intersectsHitboxes()` и `clipHitboxes()`;
- [ ] проверить на dedicated server, что ресурс модели загружается и сканер работает без клиентских классов;
- [ ] проверить in-game контакты на блоках и обычных сущностях, включая движение щупальца;
- [ ] отдельно подключить HURTBOX/player/projectile targeting после выбора механики попадания;
- [ ] добавить self/owner filtering вместе с появлением Kraken owner/group identity.

Проверенный CI build и границы реализации: `docs/create-kraken/TEST_REPORT_005_AUTHORITATIVE_HITBOX.md`.

Текущая серверная система не ограничивается обнаружением: контакты со статическими блоками и сущностями разрешаются через коррекцию chain nodes; игроки и pushable entities получают ограниченный импульс без урона; контакты с block shapes внутри Sable SubLevel также корректируют цепь и передают импульс физическому кораблю. Damage, severing и захват не реализованы.

### Step 2.5 — мягкая физика и статический мир (код реализован, in-game review pending)

- [x] заменить прямое позиционное подталкивание chain nodes на force-driven Verlet/XPBD-style интеграцию;
- [x] добавить 11 динамических узлов и закреплённое основание;
- [x] добавить compliant distance constraints и мягкие second-neighbour bend constraints;
- [x] выполнять четыре physics substeps и восемь constraint iterations на игровой тик;
- [x] добавить гравитацию, водную плавучесть и сопротивление;
- [x] сохранить низкочастотный procedural drive как мышечное воздействие на узлы;
- [x] использовать 42 model-derived OBB для contact resolution с настоящими block collision VoxelShapes;
- [x] рассчитывать минимальный SAT separation vector и распределять correction между соседними узлами;
- [x] добавить низкую restitution и tangential friction, не превращая сегменты в rigid bodies;
- [x] сделать сервер авторитетным владельцем симуляции;
- [x] синхронизировать 11 node positions клиентам и сохранять chain state в NBT;
- [ ] проверить в игре свободное провисание, сохранение гибкости, контакт с полом/стеной/углами и поведение в воде;
- [ ] измерить стоимость collision resolution на одном щупальце и проверить отсутствие дрожания/залипания.

Финальная сборка с серверной синхронизацией прошла: workflow [46325318272](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46325318272), code commit `c8ab91bcf344983a1e8f3d82bd8c83a5ff6d3f1d`, artifact ID `15334784503`. Полный отчёт: `docs/create-kraken/TEST_REPORT_007_SOFT_TENTACLE_PHYSICS.md`. Runtime не подтверждён CI.

**Границы текущего этапа:** физика блоков статического мира остаётся частью XPBD chain solver. Контакт с игроком односторонний: игрок получает импульс от щупальца, но не сдвигает узлы цепи. Неплеерские pushable entities пока сохраняют двустороннюю коррекцию и импульс. Sable/SubLevel-корабли проходят отдельный collision pass с plot block shapes и импульсом в `RigidBodyHandle`. CI подтверждает только компиляцию и упаковку; все новые контакты и ощущение жёсткости требуют проверки в Minecraft.

### Step 2.6 — entity и Sable/SubLevel contacts (код реализован, runtime review pending)

- [x] использовать 42 OBB щупальца для проверок против player/pushable entity AABBs;
- [x] корректировать соседние узлы цепи по contact normal для неплеерских pushable entities;
- [x] применять односторонний ограниченный импульс к игрокам без смещения цепи;
- [x] сохранять двусторонний ограниченный отклик для неплеерских pushable entities без нанесения урона;
- [x] искать содержащий корабельный `ServerSubLevel` по hitbox center и углам;
- [x] получать SubLevel block shapes из plot storage через `getPlot().toGlobal()`;
- [x] переводить SubLevel-local shapes в world-space OBB через `logicalPose()` и выполнять OBB-vs-OBB SAT;
- [x] передавать импульс кораблю через `ForceTotal` и `RigidBodyHandle` в точке контакта;
- [ ] проверить контакт с неподвижным, движущимся и вращающимся кораблём в Minecraft;
- [ ] настроить устойчивость и проверить отсутствие повторного разгона/проникновения;
- [ ] при необходимости добавить относительную линейную/угловую скорость и continuous collision detection.

Build verification: commit `0d68261aa3dcca133c928b36e0ed3ee8670c787e`, workflow [46327716781](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46327716781), artifact `15336389356`. См. `TEST_REPORT_008_DYNAMIC_CONTACTS_DEBUG_STICK.md`.

### Step 2.7 — масштабирование (не начато)

Только после подтверждения одной полной цепи распространить тот же контроллер и rig на восемь независимых щупалец.

## 11. Критерии готовности первого Collision Rig

- десять сегментных групп создаются без десяти дополнительных Minecraft Entity;
- у каждой группы есть основная контактная форма;
- трансформы форм совпадают с визуальной позой соответствующего сегмента;
- отладочная визуализация показывает все формы;
- при idle формы не отстают от модели;
- соседние группы не создают незакрытых щелей;
- радиусы не выходят далеко за силуэт и не оставляют незащищённые видимые участки;
- система не меняет текущее idle-поведение;
- Gradle build проходит;
- в документации отдельно зафиксированы результаты in-game проверки.

До выполнения этих критериев не объявлять коллизию щупальца готовой и не переходить к восьми щупальцам.


### Step 2.3.1 — vanilla debug integration

The custom per-part outlines now follow Minecraft 1.21.1's own F3+B state via `EntityRenderDispatcher.shouldRenderHitBoxes()`. The K mapping and custom toggle handler are removed. F3+B continues to show the vanilla white outer AABB; the green/amber outlines are drawn alongside it. The white envelope remains the engine broad-phase/culling bounds, not the custom narrow-phase geometry.


### Step 2.6.1 — debug stick and block-break cue

`debug_stick` is registered in Tools & Utilities, has a permanent enchantment glint, and is deliberately non-damaging. On right-click, the item raycasts the 42 segment OBBs, selects the nearest exact hit, and applies a lateral impulse to that segment's neighbouring chain nodes away from the player. It does not intercept or replace the normal attack action and cannot damage the tentacle. It is a physics test tool, not a weapon.

The selected future block-break cue is `SoundEvents.WITHER_BREAK_BLOCK`, corresponding to `minecraft:entity.wither.break_block`. `TentacleEntity.playBlockBreakSound(BlockPos)` provides the shared sound entry point. Block destruction itself is not implemented yet, so this helper is not called by gameplay in this stage.


### Step 2.6.2 — tentacle stiffness and one-way player contact (code implemented, runtime review pending)

- [x] lower distance compliance from `0.0008` to `0.0005`;
- [x] lower second-neighbour bend compliance from `0.07` to `0.035`;
- [x] increase solver iterations from six to eight while retaining four substeps;
- [x] exclude Player contacts from chain-node correction;
- [x] increase the bounded push applied to the player so walking into the tentacle does not shove the chain away;
- [x] leave idle wave, gravity, water response, mass gradient, model pivots and hitbox geometry unchanged;
- [ ] owner confirms the chain feels firm but still organic, not rigid;
- [ ] owner verifies players cannot displace it by walking/sprinting into the body;
- [ ] check that the stronger constraints do not cause block-contact jitter or excessive solver cost.

See `TEST_REPORT_009_TENTACLE_STIFFNESS_PLAYER_CONTACT.md`. Runtime approval is pending.

Build verification: **BUILD SUCCESSFUL**, commit `2d20847d68734a6c2c69c4dccd1b9e127b05bc9d`, workflow [46328837118](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46328837118), artifact `15337425454`. This remains build-verified only; owner runtime approval is pending.

### Step 2.6.3 — firm player collision, crush response and ship impulse

- [x] increase solver convergence to ten iterations per substep;
- [x] lower distance compliance to `0.0004` and bend compliance to `0.025`;
- [x] increase spring-like idle muscle drive to `0.024` without changing the authored idle wave or model;
- [x] keep player contacts out of chain-node correction;
- [x] handle player collision from `PlayerTickEvent.Post`, after the player's normal movement;
- [x] query the player's current AABB against all 42 exact OBBs and resolve the deepest overlap using collision-aware `MoverType.SELF` movement;
- [x] accumulate crush time per player/tentacle only when world collision blocks separation and overlap remains;
- [x] apply `cramming` damage only after ten consecutive blocked-overlap ticks, then every ten ticks;
- [x] multiply the existing debug-stick external impulse input by 3.5;
- [x] strengthen the point impulse applied to Sable-backed Aeronautics ship SubLevels;
- [ ] verify ordinary side contact and standing contact do not deal damage when the player can separate;
- [ ] verify wall/floor pinning causes damage only while blocked and overlapping;
- [ ] verify a player cannot shove or walk through the chain;
- [ ] check that the stronger chain still bends and the tip still lags naturally;
- [ ] verify the debug impulse remains controllable at base, middle and tip;
- [ ] test stationary, translating and rotating Aeronautics ships in-game.

Ship interaction still queries SubLevel block VoxelShapes and applies point impulses to the associated Sable `RigidBodyHandle`. Generic non-block physics bodies, independent kinematic children, relative-velocity response and continuous collision detection are not claimed by this step.

Implementation commits: `9a5c3e955d635c67bc7590504c9267a21732653c` and `429d161d0efd6c5d4aa2b8728e82d6d66553a818`. Build **passed** in [GitHub Actions run #64](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46332234548); artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46332234548/artifacts/15338665957), ID `15338665957`. Runtime checks are still pending. See `TEST_REPORT_010_HARD_CONTACT_CRUSH_AERONAUTICS.md`.

### Step 2.6.4 — player post-tick collision and Sable world-space SubLevel discovery

- [x] remove player separation/crush logic from `TentacleSimulation` entity tick;
- [x] resolve player OBB contacts on logical-server `PlayerTickEvent.Post`, after normal player movement;
- [x] query current player AABB against exact model-derived OBB parts and resolve the deepest penetration;
- [x] keep player contact one-way so it cannot displace chain nodes;
- [x] retain crush gating: blocked world separation plus persistent overlap for ten consecutive ticks before damage;
- [x] replace `Sable.HELPER.getContaining(worldPosition)` with `Sable.HELPER.getAllIntersecting(worldBounds)` for ship broadphase discovery;
- [x] preserve plot-storage local-block mapping, logical-pose shape conversion, exact OBB SAT, and point impulse to `RigidBodyHandle`;
- [ ] test side contact in open space and confirm the player is consistently moved out;
- [ ] verify the player cannot walk/sprint through the tentacle from either direction;
- [ ] verify ordinary contact does not damage the player and wall/floor pinning does;
- [ ] test a static Aeronautics ship and confirm the tentacle OBB is detected at multiple hull positions;
- [ ] test moving/rotating ships and check for tunneling or excessive impulses;
- [ ] inspect F3+B contours against the visible model and all contact cases.

Why this lookup changed: Sable's `getContaining(level, worldPosition)` is a storage plot locator, not a world-space SubLevel overlap query. `getAllIntersecting(level, BoundingBox3d)` delegates to the server physics system's intersection query against actual SubLevel world bounds. Only after this broadphase returns a physical SubLevel do we map local block coordinates into plot storage.

Current adapter still resolves block VoxelShapes in Sable-backed SubLevels. It does not yet resolve arbitrary Sable `ArbitraryPhysicsObject` or independent kinematic child geometry. Relative ship velocity and continuous collision detection remain unimplemented.

Code HEAD: `90270e3f430619c976337f76eb97c5ee83747e11`. **BUILD SUCCESSFUL.** GitHub Actions workflow [#68](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46333685783) passed `:kraken:neoforge:build` and uploaded artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46333685783/artifacts/15338594964), ID `15338594964`. Artifact ZIP SHA-256: `ab00cd6708fa3f924b656d4013c964a08a58308b24f12602621527a2b62dde7f`. Mod JAR SHA-256: `ac6ee9b7fbceff225bb2ca49566b0f7bbd6bcb5dd1863f4e3858f0328d31cc31`. CI confirms compile and packaging only, not Minecraft runtime acceptance.
See `TEST_REPORT_011_PLAYER_COLLISION_SABLE_WORLD_QUERY.md`.

### Step 2.6.5 — collision pipeline diagnostics

- [x] register the player post-tick handler explicitly on `NeoForge.EVENT_BUS`;
- [x] combine tracked tentacles with nearby loaded tentacle entities for player-side diagnostics;
- [x] log player OBB-nearby parts, AABB candidates, SAT contacts and max penetration;
- [x] log tentacle tracking activation and root entity AABB;
- [x] log whether the Sable physics callback runs and how many tentacles it sees;
- [x] log SubLevel query results, blocks tested, non-empty VoxelShapes, shape AABB candidates, SAT hits and applied impulses;
- [x] report the number of arbitrary physics objects without claiming they are collision-resolved;
- [ ] run the diagnostic build in Minecraft and capture the Create Kraken log markers;
- [ ] use measured counters to fix the first failing stage rather than tuning physical parameters blindly.

Diagnostic marker interpretation is documented in `TEST_REPORT_012_COLLISION_PIPELINE_DIAGNOSTICS.md`.

The diagnostic pass does not alter the authored model, OBB dimensions, spring stiffness, Sable impulse coefficients, or Aeronautics source. It is build-verified only, pending the owner runtime test.

Code HEAD: `dce66ea3b82fddfdbfd19c2192e907a27d36dc25`. **BUILD SUCCESSFUL.** GitHub Actions workflow [#75](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46335036185) passed `:kraken:neoforge:build` and uploaded artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46335036185/artifacts/15339602384), ID `15339602384`. Artifact ZIP SHA-256: `99c91a1fce7d509c44ee0671fb0cde93367f1ae711e85ec73147e57e6c4357a4`. Mod JAR SHA-256: `7d3c8ad15dbdd7ababb47d21c0ce9651fe84f0bf1ac2db02fe750a0aa6cb46c4`. CI confirms compile and packaging only; Minecraft runtime behavior is not verified.


### Step 2.6.6 — Sable plot-storage coordinate correction

- [x] remove the duplicate plot-offset conversion after the inverse `logicalPose()` transform;
- [x] read the plot-storage block state using the transformed `blockPos` directly;
- [x] preserve the existing world-shape transform, OBB SAT and rigid-body impulse path;
- [x] add player separation outcome fields to the diagnostic log without changing player response behavior;
- [ ] runtime-test Build #77 against a physical Aeronautics ship and a player;
- [ ] confirm non-empty ship VoxelShapes, SAT contacts and impulses in the next log;
- [ ] confirm whether the player actually clears the overlap using the new movement diagnostics.

The bug was a double application of the Sable plot offset: the inverse logical-pose result already represented plot-storage coordinates, but the old helper converted it through `LevelPlot.toGlobal` a second time. Full reasoning: `TEST_REPORT_013_SABLE_PLOT_STORAGE_COORDINATES.md`.

Build #77 passes compilation and packaging. No runtime acceptance is claimed.


### Step 2.6.7 — Native block-like player collision

- [x] register an Entity movement-collider Mixin in the Kraken NeoForge module;
- [x] add the world AABB of each nearby model-derived OBB as a VoxelShape for Player movement on client and server;
- [x] allow vanilla movement clipping to handle side, vertical, landing and step-up collisions;
- [x] remove the post-tick player push handler to avoid competing responses;
- [x] log the number of virtual VoxelShapes added to the server player movement collision pass;
- [x] compile/package with the new Mixin config (Build #84 passed; refmap mapping remains a runtime verification item);
- [ ] test collision, sprinting, jumping, standing and walking across the top of the tentacle in Minecraft;
- [ ] confirm ship/Sable interaction remains unchanged.

The player collision envelope uses axis-aligned bounds around the 42 OBB parts because vanilla VoxelShape movement collision is axis-aligned. Strongly rotated parts may therefore have a larger solid envelope than the visual OBB. No actual world blocks are placed. See `TEST_REPORT_014_BLOCKLIKE_PLAYER_COLLIDERS.md`.


### Step 2.6.8 — Root AABB separation and model-derived render bounds (Build #104 restart)

- [x] retain root Entity `noPhysics` and explicitly keep it non-pushable;
- [x] keep the root Entity AABB for engine indexing and broad-phase queries only;
- [x] retain the 42 model-derived OBB segment shapes as physical tentacle geometry;
- [x] build renderer culling bounds from the union of all 42 OBB bounds over previous/current chain poses;
- [x] expand culling bounds for yaw interpolation;
- [x] move light sampling near the base rather than the high default eye-height;
- [ ] owner-test root-vs-segment collision behavior, lighting under a roof and rendering while the chain bends outside the root AABB.

The large root AABB is deliberately retained for engine indexing and AI broad-phase search. It is not the physical tentacle collider. See `TEST_REPORT_022_BUILD104_FOUNDATION_ROTATING_BASE_TRIANGLE_AND_CULLING.md`.


Build #116 passed compile/package on `rebuild/build104-foundation`, run [46516192183](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46516192183). Root AABB/culling/light probe changes compile. Runtime visibility and collision review remain pending.


### Step 2.6.9 — terminal prey contact, outbound throw clearance and cached culling (Build #117)

- [x] detect target contact through SAT against the final three model OBBs (segment indices 7–9);
- [x] do not apply the normal entity-repulsion impulse to the target currently assigned to this tentacle;
- [x] during outward fast Player flight, omit only the source tentacle's virtual voxel colliders and its SAT correction;
- [x] retain ordinary world-block collision and collision with other tentacles;
- [x] cache the 42-part previous/current culling envelope once per client tick rather than recomputing it per render query;
- [ ] runtime-test terminal OBB contact, throw clearance, roof lighting, and culling while the chain bends outside the root AABB.

The Player flight filter requires horizontal speed of at least 1.2 blocks/tick and an outward direction dot product above 0.70. It is based on actual velocity, not a timer or a scripted movement state. Build #117 compile/package verification passed; runtime validation remains pending.


### Step 2.6.10 — segment-7 target anchor and reach-limited lift (Build #124)

- [x] use terminal segment index 7 (third link counted from tip) as the target-supporting side of the wrap;
- [x] derive the target's horizontal support point from the current world-space midpoint of segment 7 and its AABB;
- [x] reserve links 8 and 9 for the remaining triangular wrap;
- [x] calculate an absolute root-relative maximum target-feet height using only rest links 0–6 and horizontal root-to-target distance;
- [x] move only by the remaining difference to the permitted final height; Small nominal cap = 10 blocks, Big scales by its model-scale ratio;
- [x] use the original capture AABB plus smooth lift offset as the solver reference, avoiding live-bounds feedback;
- [x] add a ServerPlayer tick movement opportunity through the existing Entity.move capture substitution;
- [ ] runtime-test segment-7 support and the two-link tip wrap with both Mobs and Players;
- [ ] test targets starting at root height and +5 blocks; verify final height never exceeds the cap and falls below it when horizontal reach requires;
- [ ] verify the Player client position is not reset by the ServerGamePacketListenerImpl movement packet path;
- [ ] check that the proximal seven links retain visible reserve rather than stretching fully.

The exact algorithm and Build #124 test boundary are recorded in `TEST_REPORT_024_TERMINAL_ANCHOR_SAFE_LIFT_PLAYER_MOVEMENT_AND_ROTATION.md`. Build #124 passes compile/package only; runtime acceptance is pending.

### Step 2.6.11 — vertical support triangle and passenger anchor (Build #135)

- [x] place segment index 7 as the lower support bar under the captured target;
- [x] use segment indices 8 and 9 as the two upper sides that meet at the apex and close the vertical triangle;
- [x] derive apex offset/height from the actual rest lengths of links 7–9;
- [x] position the target feet from the actual world-space midpoint of segment 7, with a small clearance;
- [x] soften only the terminal bend constraints as capture progresses while retaining the ordinary segment-distance constraints;
- [x] mount a captured Player to the existing TentacleEntity as a hidden synchronized position carrier, with a double-precision CompoundTag world anchor derived from segment 7;
- [x] keep the Player's rendered pose upright by redirecting the passenger check in HumanoidModel.setupAnim while the synchronized capture lock is active;
- [x] block manual `stopRiding` on client and server while capture is locked; clear the lock before intentional release;
- [ ] verify in Minecraft that a Player's feet follow segment 7 through LIFTING/HOLDING, without snapback, sitting pose or manual dismount;
- [ ] verify the same vertical geometry with Mob targets and both tentacle scales;
- [ ] verify release clears the passenger state and throw velocity is applied normally.

Build #135 (Actions run [46533756976](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46533756976)) passed compile/package. Runtime acceptance remains pending. See `TEST_REPORT_025_VERTICAL_SUPPORT_TRIANGLE_PLAYER_ANCHOR_AND_STATIONARY_YAW.md`.
