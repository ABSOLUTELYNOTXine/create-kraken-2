# Create: Kraken — концепция и игровая спецификация

Статус: исходная концепция проекта, зафиксированная до реализации первого прототипа.

## 1. Краткая формулировка

Create: Kraken — аддон к Create Aeronautics для Minecraft 1.21.1 NeoForge, который добавляет гигантского процедурного кракена, специализирующегося на нападении на физические корабли.

Главный игровой образ — кракен, который подплывает к кораблю снизу, удерживает его щупальцами, мешает движению, проникает щупальцами на палубу, хватает экипаж и постепенно разрушает судно.

Ключевое отличие проекта — процедурные щупальца, а не набор заранее созданных анимаций монстра.

## 2. Основная идея существа

Кракен состоит из центрального тела и настраиваемого числа самостоятельных щупалец. Точное число ещё не утверждено: сейчас вероятнее шесть, но рассматривается диапазон шесть-восемь. Центральное тело несёт точки крепления щупалец и декоративный клюв.

При этом слово «кракен» описывает цельное существо в игровом и художественном смысле. С точки зрения поведения основными активными частями являются щупальца.

Каждое щупальце:
- существует как отдельный экземпляр управляемой сущности/системы;
- имеет собственное состояние;
- имеет собственный процедурный контроллер;
- независимо выбирает и выполняет локальные действия;
- рассчитывает форму своей цепи;
- реагирует на физические контакты;
- может получать повреждения;
- в будущем может быть полностью отделено от кракена.

Центральное тело на раннем этапе планируется как визуальная часть. Оно не должно становиться монолитным контроллером, который вручную анимирует все щупальца.

## 3. Независимые щупальца и их количество

Окончательное количество полноценных щупалец пока не зафиксировано. Шесть — текущий вероятный вариант, но восемь также остаётся возможным. Архитектура должна поддерживать изменяемое количество экземпляров по числу доступных точек крепления.

Все щупальца имеют одинаковую базовую длину в пределах одного экземпляра кракена. Различия в их текущем положении, изгибе, степени растяжения визуальной траектории и характере движения появляются из-за физических условий и самостоятельной логики, а не из-за восьми уникальных анимационных клипов.

В дальнейшем допускаются:
- разные начальные направления;
- разные фазы idle-движения;
- независимые цели;
- разные точки контакта с одним кораблём;
- разные текущие нагрузки;
- разная степень повреждения;
- независимые состояния захвата и освобождения.

Не следует создавать отдельные несвязанные классы только ради различий в положении или поведении.

## 4. Процедурная генерация и процедурная физика — разные слои

Эти понятия связаны, но не являются одним и тем же.

**Процедурная генерация** задаёт параметры экземпляра: базовую длину, число сегментов, профиль толщины, начальную ориентацию, начальную форму и другие параметры модели.

**Процедурная симуляция** каждый шаг вычисляет новое состояние щупальца: положения узлов, скорости, изгиб, ограничения, реакции на столкновения и поведение.

**Рендеринг** превращает состояние цепи в видимую поверхность с непрерывной формой, текстурой, нормалями и корректной интерполяцией.

Наличие процедурной анимации само по себе ещё не означает полноценную физику. Важный долгосрочный критерий — рассчитанная форма должна быть пригодна для столкновений и взаимодействия с физическими объектами.

## 5. Главная цель взаимодействия с кораблём

Кракен охотится на реальные физические корабли, а не на произвольные группы блоков, которые лишь внешне напоминают судно.

Система распознавания корабля в будущем должна учитывать совокупность признаков. Возможные категории признаков:
- габариты физического объекта;
- объём и форма;
- масса и распределение массы;
- связность конструкции;
- нахождение на воде;
- характер движения;
- наличие функциональных элементов движения или управления;
- соответствие минимальным и максимальным поддерживаемым размерам.

Это не должно быть проверкой только по одному блоку, одному тегу или одному внутреннему имени. Система не может достоверно определить намерение игрока; она должна оценивать измеримые свойства физического объекта.

Точная формула, веса признаков, пороговые значения и способ получения данных пока не утверждены. Не придумывай их как уже принятый дизайн. Они должны быть разработаны после изучения доступных API и тестов.

## 6. Масштаб кракена

Кракен должен подстраиваться под фактические характеристики подходящего корабля. Идея не предполагает три заранее подготовленные модели «маленький / средний / большой».

Возможная будущая схема:
1. Получить физические габариты и характеристики корабля.
2. Найти его центр масс и систему координат физического объекта.
3. Рассчитать размер центрального тела и длину/досягаемость щупалец.
4. Создать нужное число экземпляров общего контроллера щупальца по доступным точкам крепления.
5. Распределить начальные направления и точки захвата.

Все щупальца одного кракена должны иметь одинаковую базовую длину. Масштабирование может менять эту длину между разными кракенами, если это будет необходимо для кораблей разного размера.

Бесконечный масштаб не требуется. Для чрезвычайно больших, нестандартных или неподдерживаемых конструкций должен существовать понятный отказ от атаки либо отдельный предел поддерживаемого размера. Кракен не обязан атаковать любую постройку независимо от её габаритов.

Конкретная формула масштабирования пока не утверждена.

## 7. Предполагаемая сцена нападения

Ниже описана желаемая последовательность как игровая цель, а не как уже реализованный алгоритм.

1. Корабль проходит по воде.
2. Кракен приближается под ним.
3. Центральное тело остаётся под кораблём.
4. Щупальца окружают корпус и ищут подходящие точки захвата.
5. Несколько щупалец фиксируются на корпусе, другие ищут область движителей или доступные части судна.
6. Корабль теряет возможность свободно двигаться.
7. Игроки видят тряску/напряжение судна и слышат низкий звук скрипа или разрушения.
8. Щупальца поднимаются к борту и палубе.
9. Некоторые из них пытаются захватить игроков и переместить их к клюву.
10. Кракен может повреждать корабль и отрывать отдельные участки конструкции.
11. Игроки могут повредить сами щупальца и в конечном счёте вынудить кракена отступить.

Порядок, условия переходов и точные игровые цифры остаются предметом дальнейшего дизайна.

## 8. Удержание корабля

Нежелательно просто отключать управление кораблём или искусственно замораживать его как единственный способ остановки.

Целевая идея — физическое удержание: щупальца создают силы и ограничения, которые мешают кораблю двигаться, а не просто скрыто выключают его физическую симуляцию.

Центр масс полезен для размещения центрального тела и оценки нагрузки, но не должен становиться единственной точкой захвата. Реальные контакты должны распределяться по различным частям корпуса.

В будущем можно рассматривать:
- удерживающие силы в точках контакта;
- противодействие линейному движению;
- противодействие вращению;
- ограничения на перемещение отдельных узлов;
- контакт с доступными движителями/рулевыми блоками;
- разрушение отдельных блоков при достаточной нагрузке.

Не делай вывод, что любой конкретный корабль обязательно имеет винты или конкретный тип руля. Система должна работать с фактической конструкцией и её возможностями.

## 9. Взаимодействие с игроками

В перспективе щупальца смогут самостоятельно искать игроков на палубе, захватывать их и переносить к клюву.

Захват должен быть отдельным состоянием поведения конкретного щупальца. Он не должен ломать работу остальных щупалец или передавать все их трансформации в центральное тело.

Целевая последовательность:
- найти допустимую цель;
- подойти к ней;
- установить захват;
- удерживать цель;
- постепенно перемещать к клюву;
- завершить игровое действие либо отпустить цель.

Игрок должен оставаться игровым объектом с корректным серверным положением и сетевой синхронизацией. Не использовать телепортацию в клюв как замену физическому перемещению.

Точные условия освобождения игрока и защиты от сетевого рассинхрона пока не утверждены.

## 10. Разрушение корабля

Кракен должен в будущем иметь возможность отрывать отдельные участки корабля и выбрасывать их за борт.

Это должно учитывать физическую систему Aeronautics/Sable. Изменение состава физического корабля может требовать обновления его коллайдеров, массы, центра масс, связности и состояния физического тела.

Обычного удаления блока из мира недостаточно, если физический движок продолжает использовать старую структуру. Любая реализация разрушения должна быть проверена с реальными физическими контрапциями.

Эта механика не входит в первый прототип.

## 11. Повреждение и отделение щупалец

Предполагается два уровня повреждений.

**Локальное повреждение сегмента:** отдельный участок щупальца теряет целостность или рабочую эффективность. Конкретное визуальное и физическое поведение повреждённого сегмента ещё не утверждено.

**Полное отделение щупальца:** одно из восьми щупалец перестаёт удерживать корабль и не возвращается в обычный цикл поведения.

Желаемая игровая идея: если игрокам удаётся вывести из строя значительную часть активных щупалец, кракен вынужден отступить. Два оставшихся щупальца могут использоваться, чтобы освободиться и отплыть.

Это пока проектное правило, а не реализованная или окончательно сбалансированная механика.

## 12. Визуальный стиль и анимация

Основное визуальное требование — непрерывные органические щупальца, похожие на реальные гибкие конечности, а не на механические шарниры.

У щупалец не должно быть набора заранее заданных анимаций, управляющих всей формой цепи. Положение каждого участка должно вытекать из процедурной симуляции.

Возможны отдельные анимации клюва и центрального визуального тела. Это не противоречит процедурным щупальцам.

В референсе владельца кракен находится под большим кораблём, щупальца поднимаются по бортам и обхватывают судно. Это художественный ориентир композиции, а не техническая схема, которую нужно жёстко кодировать.

## 13. Текущий scope и будущие этапы

### Этап 001 — тест одного щупальца
- одна сущность;
- summon-команда;
- непрерывный procedural idle;
- движение всей цепи;
- модель, предоставленная владельцем;
- стабильная регистрация и рендер;
- ручное тестирование.

### Этап 002 — качество одной цепи
- улучшение динамики;
- устойчивые ограничения длины и изгиба;
- взаимодействие с геометрией мира;
- столкновения с простыми объектами;
- тесты на устойчивость и производительность.

### Этап 003 — интеграция в физический SubLevel
- корректные координаты;
- преобразования local/logical/world space;
- движение относительно корабля;
- столкновения с физическим объектом;
- отсутствие визуального проникновения при поддерживаемых сценариях.

### Этап 004 — группа независимых щупалец
- общий класс/система экземпляров;
- количество задаётся точками крепления центрального тела;
- независимые состояния и локальные контроллеры;
- разнесённые базовые направления;
- согласование поведения через общий координатор задач;
- отсутствие взаимных конфликтов и дублирующего преследования одной цели.

### Этап 005 — тело и общая система кракена
- центральное тело;
- клюв;
- точки крепления и поворотные основания для каждого активного щупальца;
- синхронизация и масштабирование.

### Этап 006 — поиск и оценка корабля
- поиск физических объектов;
- проверка размеров;
- оценка конструкции;
- фильтрация неподходящих объектов.

### Этап 007 — удержание и нападение
- выбор точек захвата;
- распределение задач;
- остановка корабля физическими силами;
- доступ щупалец к палубе.

### Этап 008 — игроки и повреждения
- захват игрока;
- перенос к клюву;
- повреждение сегментов;
- отделение щупалец;
- разрушение корабля.

Этапы — порядок исследования и разработки, а не обещание, что все функции должны быть начаты одновременно.


## 14. Owner decision from 2026-11-30: two models and rotating mounts

The primary authored assets will be a central body model and a separate tentacle model. The body model contains attachment locators for tentacles. These are transform/pivot markers and do not need to be visible geometry; separate tentacle instances are created at and remain attached to those locators.

Each tentacle has its own base (segment_00_base in the current model). It attaches to a rotating body-side mount. The mount stays fixed at its pivot on the body and rotates relative to it; the tentacle chain's pinned root follows the mount position and orientation. The rest of the chain must not be rotated as one rigid object: it continues to bend and simulate through the existing solver.

The beak is part of the decorative body presentation for now. Do not implement beak attacks, collision, capture, or damage yet.

The tentacle count is not finalized. Six is currently more likely, but the architecture must not be hardcoded to six or eight. Active tentacle instances are created from the available body attachment locators.

Full technical detail: KRAKEN_BODY_AND_TENTACLE_MOUNT_DESIGN.md.


## 15. First cooperative AI implementation (prototype)

The first behavior implementation is deliberately narrow:

- Each tentacle owns a `TentacleBrain` with `IDLE`, `APPROACHING`, and `CONTACT` states.
- The first discoverable target type is a non-player Minecraft `Mob`. The first action is approach only; no attack, damage, grabbing, or player capture.
- A `KrakenMind` coordinates tentacles that share one parent Kraken UUID. It preserves valid assignments and reserves one tentacle per Mob target by default, so multiple tentacles do not all pursue the same ordinary mob.
- The target assignment is converted into a bounded steering input for the existing XPBD chain. The brain does not directly set chain nodes.
- The final tentacle count remains undecided and the implementation is count-independent.

Standalone summoned tentacles currently form separate owner groups. Actual multi-tentacle cooperation must be tested after the central body entity attaches several tentacles using its stable UUID and mount indices. See `TEST_REPORT_015_COOPERATIVE_TENTACLE_BRAIN.md`.


## 16. Future tentacle capture, attacks and enclosure escape

The owner-approved future gameplay requirements are specified in `TENTACLE_COMBAT_CAPTURE_BEHAVIOR.md`. They extend the first approach AI but are not implemented yet.

The tentacle must escape a true block enclosure by recoiling backward, bracing against the rear obstruction and making a short forward block-breaking burst with the previously agreed short sound cue. It must wrap Mobs and players procedurally around their body using multiple segments, then restrain them; no riding/passenger or tip-mounted capture. A wrapped target may be slammed onto a verified solid ground/ship-deck surface or thrown with release velocity/inertia as the chain procedurally uncoils. A player is released by severing/detaching the tentacle holding them. The detached tentacle enters ragdoll for ten minutes, floats on the water surface when submerged and then disappears.

The current model is being resized smaller. All behavior distances and contact positions must derive from the final model geometry and chain rest lengths. These requirements must not be mistaken for implemented behavior; only the initial Mob-approach AI exists at this point.


## 17. Player corner-penetration correction

A supplemental post-movement SAT correction was added for the reported case where a player can enter a segment corner at a shallow diagonal angle. It checks the player's AABB against the exact model-derived OBBs and applies a bounded separating translation only when a candidate position is clear of ordinary world collision. The existing AABB/VoxelShape collider path remains for vanilla movement and standing support. Build #95 passed; runtime acceptance remains pending. See `TEST_REPORT_016_PLAYER_CORNER_PENETRATION.md`.

## 18. Stronger target pull tuning

The owner reported that the first Mob approach was too weak. Target-driven muscle strength was increased from `0.018` to `0.075`, influence is shared farther down the chain using `weight * (0.35 + 0.65 * weight)`, and the maximum steering error now scales with 55% of actual chain reach. Original idle behavior and XPBD stiffness/compliance remain unchanged. See `TEST_REPORT_017_STRONGER_TARGET_PULL.md`. This tuning still requires a successful build and owner runtime review.


## 19. Obstacle-aware target approach

The first target approach pass now uses block-aware local route selection. Before steering directly toward a Mob, the brain ray-tests the path against block collision shapes. On obstruction, it evaluates nearby detour waypoints around the first blocking shape and scores them for distance, line-of-sight beyond the waypoint and chain turn smoothness. It follows the selected waypoint until it is reached or invalidated. If no usable waypoint exists, it pauses target-directed pull and retries rather than repeatedly pushing into the block.

Target muscle strength is reduced from the Build #96 value of `0.075` to `0.055`. The original idle behavior and XPBD physical solver remain unchanged. This is local obstacle avoidance, not a complete global 3D pathfinder. See `TEST_REPORT_018_OBSTACLE_AWARE_APPROACH.md`.


## 20. Living tentacle sensing, player targets and coherent model scaling

The first approach brain has been expanded beyond perfect target homing:

- Targets are `LivingEntity`, including Players. Spectators are ignored.
- A target is acquired only when the tip has a clear block-collision path to its near-facing bounding-box surface.
- The brain aims at the nearest point on the target's body bounds rather than the center.
- It samples target position every five ticks, estimates velocity with smoothing and a speed cap, and predicts only three ticks ahead.
- When the target passes out of sight, the brain can use its last observed position for up to 35 ticks, then returns to searching. It does not continuously track a hidden entity through a wall.
- Without a target, it makes a slow exploratory sweep with a low steering gain. Existing chain wave motion and XPBD physics remain.
- A stall detector uses the actual block-contact snapshot to attempt another local detour and temporarily avoids repeating a failed waypoint.

The current code-driven size parameter is `TentacleModelScale.MODEL_SCALE = 0.5`. It scales local render geometry, debug outlines, server collision OBBs, simulation rest nodes/reach, idle-wave amplitudes and contact correction. Never scale only the renderer. The current committed .bbmodel resource has not been replaced in this change; confirm its segment hierarchy/pivots when the owner's final asset is added.

This is still approach/testing behavior only. Players are now valid targets, but procedural wrapping, restraint, attacks and damage remain separate future work. See `TEST_REPORT_020_LIVING_CEPHALOPOD_BEHAVIOR.md`.


## 21. Controlled motion, size variants and first capture/throw pass

The appendage now has two entity variants sharing one code path: Big (`0.634`, approximately 20.0 blocks tall) and Small (`0.5`, approximately 15.8 blocks tall). The legacy `create_kraken:tentacle` remains a Big alias. Entity dimensions, rendered geometry, collision OBBs and simulation rest lengths use the same per-entity scale. The currently committed Blockbench asset remains the source geometry until the owner's revised model is added.

The target motor is now damped and rate-limited: target gain `0.035`, search gain `0.003`, per-node step cap `0.018` of the local rest length per substep, air damping `0.93`, water damping `0.90`, and slower/lower-amplitude idle muscle drive. The destination point is also rate-limited to `0.055` of average link length per game tick. During capture, approach and most idle drive are reduced.

The first procedural capture chain is now implemented for Mobs and Players: `WRAPPING` over 24 ticks, target restraint through the capture manager, variable `HOLDING` for 55–145 ticks, then a 14-tick `THROWING`/uncoil phase with release velocity derived partly from the actual tip velocity, followed by 18 ticks of `RECOVERING`. No passenger mounting or teleportation is used, and this pass applies no damage.

Slam, damage, severing/ragdoll and block-breaking escape remain unimplemented. Runtime testing is required for coil placement, player restraint, variable hold, throw direction and settling. See `TEST_REPORT_021_CONTROLLED_CAPTURE_THROW_AND_SIZE_VARIANTS.md`.


## 22. Build #104 restart foundation — triangular terminal wrap, visible lift, rotating base and culling

The active restart branch `rebuild/build104-foundation` is based directly on Build #104 commit `f9d8f1f7c94a3a948d7750e4844e1c476265077a`. The Build #104 capture manager and Player/Mob Entity.move Mixin remain unchanged. No passenger mount, Player post-tick controller, repeated teleport correction or scripted throw controller is introduced.

The final three physical model links (segment indices 7–9) are guided into a closed triangle. Their angular steps are computed from the actual link rest lengths. Only adjacent terminal bend constraints soften while wrapping; link-distance constraints remain active. Player lift is raised to `max(2.4 blocks, 1.35 × Player height)`, while Mob lift remains at the Build #104 rule.

The pinned root now slowly sweeps yaw while searching and turns smoothly toward a selected target at a capped 2.4 degrees per tick; yaw is held during capture phases. The root Entity remains non-physical and non-pushable, with the original large AABB retained only for indexing and broad-phase search. Physical geometry remains the 42 model-derived segment OBBs. The light probe samples near the base, and culling bounds are derived from the full OBB silhouette rather than the root Entity AABB.

The early Build #99 wave shape and idle muscle are restored while retaining Build #104 damping and node speed limits. See `TEST_REPORT_022_BUILD104_FOUNDATION_ROTATING_BASE_TRIANGLE_AND_CULLING.md`.


Build #116 on `rebuild/build104-foundation` passed compilation and packaging. Actions run [46516192183](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46516192183), artifact ID `15425271574`. ZIP SHA-256: `50a3b8e2261866ad76b0b974286e1d5b43a6422ad43e192976504b2b3c61b2d4`; mod JAR SHA-256: `42f2c80fbc0bb96ebd25bbcf10d4fa5af9b962ff52e8aada6ed0787a05faa4422`; Sources JAR SHA-256: `2695b937d1580b76d7f67c8634979bf490230827eb483b9a3854f58ec142c19c`. Artifact contents were inspected. This is compile/package verification only; runtime acceptance is pending.


## 23. Build #117 — target contact, triangular closure and full lift

Build #117 keeps the Build #104 capture/restrain route but fixes its approach endpoint: target Y is now the target's body center rather than the upper AABB face. Target selection is based primarily on base-to-target distance, limited to 90% of chain reach, and KrakenMind can switch from a stale target when a substantially nearer candidate appears.

Capture begins on SAT contact with the final three model OBBs (indices 7–9), and the assigned target is exempt from the tentacle's entity push impulse. Terminal wrap spring is 0.95 and WRAPPING lasts 30 ticks. Player and Mob lift use the same formula, capped at 10 blocks or 65% of model reach, and LIFTING lasts 24 ticks to respect the existing 0.65-block-per-tick capture movement cap.

The thrown Player is ignored by the source tentacle's OBB collision shapes and SAT correction while moving outward quickly; world blocks and other tentacles remain collidable. Base yaw uses a damped angular velocity, tracking interval is one tick, and OBB culling bounds are cached once per client tick. See `TEST_REPORT_023_TARGET_CONTACT_LIFT_AND_MOTION_STABILITY.md`.

Build #117 compile/package verification: **SUCCESS**, Actions [46520140357](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46520140357), artifact ID `15427845436`. Runtime acceptance remains pending.


## 24. Terminal target grip and absolute height budget (Build #124)

The target is supported by the third link counted backward from the tip: model segment index 7. The two tip-most links (indices 8 and 9) complete the triangular wrap. The target follows the actual midpoint/support surface of segment 7; it is not attached to the tip or a passenger seat.

The nominal maximum target feet height is measured from the tentacle root. For `tentacle_small` (scale 0.5) it is 10 blocks above the root, not 10 blocks above the target's original position. The controller derives an additional horizontal-distance/usable-reach limit from the first seven rest links, leaving the final three links for the wrap. It therefore requests only the remaining lift up to the permitted final height. Big scales the nominal cap proportionally to its model scale. During LIFTING, the target follows segment 7's actual current pose, while the triangle uses a fixed initial capture AABB translated by the smooth lift offset.

A new ServerPlayer tick Mixin gives captured Players an ordinary `Entity.move` call and reuses the same capture manager as Mobs. This is a movement-path attempt, not a verified fix: the Player client/server position path must be tested in Minecraft, especially reconciliation from later movement packets. No passenger mount or scripted teleport is introduced.

Target-facing yaw now uses a proportional angle-following step based on the owner's Ancient Nature reference: wrap the yaw difference, clamp it to ±30 degrees, multiply by 0.36. Idle sweep remains 0.12 degrees/tick.

See `TEST_REPORT_024_TERMINAL_ANCHOR_SAFE_LIFT_PLAYER_MOVEMENT_AND_ROTATION.md`. Build #124 compile/package passes; runtime approval remains pending.

## 25. Vertical terminal grip and Player anchor passenger (Build #138)

This section supersedes the Build #124 description in section 24 where it conflicts.

The last three real links form a vertical triangle around the target. Segment index 7, the third link counted backward from the tip, is the lower support bar and target anchor. Segment 8 connects one end of the bar to the upper apex, and segment 9 closes the other side. The Player/Mob target follows the actual midpoint of segment 7 plus a small support clearance. The triangle dimensions are derived from the rest lengths of these three links. Capture-only bend compliance is softened progressively; segment-distance constraints remain active.

Captured Players use the existing `TentacleEntity` as an invisible passenger position carrier. The synchronized CompoundTag anchor stores the desired world-space feet position as double-precision X/Y/Z and follows segment 7 during lift and hold. Vanilla passenger positioning subtracts `passenger.getVehicleAttachmentPoint(vehicle)` from `vehicle.getPassengerRidingPosition(passenger)`; therefore the carrier returns the segment-7 feet anchor plus that passenger attachment offset, leaving the Player entity position exactly at the feet anchor. The Player pose Mixin runs at the head of `PlayerModel.setupAnim` and clears the inherited `EntityModel.riding` flag whenever the Player's vehicle is a `TentacleEntity`, after the vanilla renderer has set the riding flag but before the sitting limb pose is applied. Client and server both block `stopRiding` while the capture lock is active; the lock is cleared before intentional release. The client collision Mixin excludes a Player riding a `TentacleEntity` from that tentacle's virtual OBB collider injection and SAT ejection, preventing the collision solver from pushing the passenger away from its own support link. No visible Armor Stand, seat model, prompt or chat hint is created. The Player passenger path replaces the old ServerPlayer movement-only attempt; `ServerPlayerCaptureMixin` skips already-mounted Players to avoid double movement. Mobs retain the original capture-manager movement path.

Root target-facing yaw uses the stationary Ancient Nature factor: wrapped error clamped to ±30 degrees, followed by 0.08 of that error per tick. Idle sweep remains 0.12 degrees per tick.

See `TEST_REPORT_025_VERTICAL_SUPPORT_TRIANGLE_PLAYER_ANCHOR_AND_STATIONARY_YAW.md`. GitHub Actions run #138 passed compile/package; artifact ZIP and JAR hashes are recorded in the report. Minecraft runtime acceptance remains pending.

## 26. Build #150 — final Player capture controls and terminal bend compliance

This section supersedes the Player pose/passenger details in section 25 and the terminal-wrap tuning wherever they conflict.

The captured Player's desired entity position remains the world-space feet anchor on the midpoint of segment 7. Minecraft's passenger updater applies the vehicle passenger-riding position and subtracts the passenger's own vehicle attachment offset. Therefore `TentacleEntity.getPassengerRidingPosition` returns the stored feet anchor plus `passenger.getVehicleAttachmentPoint(this)`, so the final Player position is the segment-7 feet anchor rather than a root-AABB seat position.

The client pose Mixin runs at the head of `PlayerModel.setupAnim`, after the vanilla renderer has marked the model as riding and before the Humanoid/Biped model applies its sitting limb pose. A Player riding a `TentacleEntity` is rendered upright. During the capture lock, Shift-to-crouch input and `Pose.CROUCHING` are rejected, while `stopRiding` remains blocked until intentional release. The same tentacle's virtual OBB insertion and SAT ejection are skipped for its own passenger, but other Players and world blocks retain normal collision behavior.

The terminal triangle continues to use the three actual final links: segment 7 forms the support bar, segments 8 and 9 form the rising sides. Bend compliance at the two terminal joints (indices 7 and 8) increases to `0.025 + 8.0 × wrapProgress²`; the transition bend (index 6) increases by at most 0.35. Link-distance compliance is unchanged, preserving the three physical link lengths. Wrap muscle strength is 2.8, and the chain gets 42 ticks to close before lift begins.

Build #150 is compile/package-verified, not runtime-approved. Exact artifact hashes and owner test matrix: `TEST_REPORT_027_PASSENGER_POSE_ANCHOR_AND_OBB_SELF_COLLISION.md`.


## 27. Player pose Mixin runtime descriptor correction

The Build #150 owner log showed that the client Mixin handler declared `Player` where the runtime `PlayerModel.setupAnim` descriptor expects `LivingEntity`. The handler now accepts `LivingEntity` and narrows to `Player` inside the body before applying the existing upright-pose change. This is a runtime Mixin compatibility correction only; it does not change the segment-7 passenger anchor, collision behavior, capture sequence or AI. See `TEST_REPORT_028_PLAYER_POSE_MIXIN_DESCRIPTOR_FIX.md`. Build #151 passed compilation and packaging on code commit `365a1e4644b120fd456e443d1c8cdd7f389c6804`; Actions run [46660524612](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46660524612), artifact ID `15494666643`. The compiled handler descriptor was inspected and matches `LivingEntity`. Minecraft runtime approval remains pending.


## 28. Build #152 — client passenger removal after Player throw

After Build #151, the owner confirmed that Player lift works, but the Player remains suspended after release. The stopRiding capture guard now runs only on the logical server. Server-side manual dismount remains rejected while locked; client Shift/crouch suppression remains active, but the client no longer cancels the server's authoritative passenger-list update when its synchronized lock is one packet behind. Build #152 passed compilation and packaging. Minecraft runtime release behavior remains pending owner confirmation. See `TEST_REPORT_029_CLIENT_PASSENGER_RELEASE_FIX.md`.


## 29. Build #153 — prevent AABB snap at Player throw release

The release path now arms a synchronized 12-game-tick collision grace for the just-released Player and the exact tentacle that released them. The client arms its local copy from the passenger-removal `stopRiding` hook; this closes the packet-order gap. That Player skips only the releasing tentacle's virtual segment colliders and SAT correction during the transition. World blocks and other tentacles remain collidable. The segment-7 dismount anchor, throw point and velocity are unchanged. Build #153 passed compile/package and artifact inspection; live runtime approval is pending. See `TEST_REPORT_030_RELEASE_AABB_SNAP_GRACE.md`.


## 30. Player release correction after Build #153 runtime rejection

Owner runtime testing rejected Build #153: the Player still snapped to the root Entity AABB maximum and did not receive the throw. The dismount callback runs after vanilla has already removed the Player from the passenger list, invalidating the old `hasPassenger` guard. The tentacle now returns its saved segment-7 feet anchor unconditionally for Player dismount callbacks. The release manager also sends the throw motion packet directly to the owning ServerPlayer after setting server velocity. Root AABB dimensions, segment OBBs, collision grace and throw tuning remain unchanged. See `TEST_REPORT_031_DISMOUNT_ANCHOR_AND_PLAYER_VELOCITY_SYNC.md`; Build #154 CI compile/package and artifact inspection passed; the owner also confirmed that the Player release anchor and throw work in-game.


## 31. Procedural segment hand-off and synchronized whip release

The current terminal capture is a three-link vertical triangle: segment 7 is the third link from the tip and the support bar; segment 8 is the second from the tip; segment 9 is the tip. The target now follows a model-pose-derived cubic path from its initial capture point through the world-space midpoints of segments 9 and 8 to the live segment-7 support point during the same 42 ticks that close the triangle. The target is not transferred by a one-tick position jump. LIFTING starts only when the target is near the support; a bounded 16-tick settle window aborts the capture in place if that hand-off cannot finish.

The wind-up translates both the target and the physical wrap goal backward from the grip point. The forward stroke advances both while the triangle opens. Release occurs at tick 8 of the 10-tick stroke, while the target is still moving forward and the triangle has opened substantially. Recovery continues from the remaining opening fraction rather than resetting the wrap closed. Visible target sensing is once per tick with duplicate-sample protection and a short velocity lead; hidden-target prediction remains bounded.


Build #155 compile/package and downloaded artifact inspection passed. GitHub Actions Build #155: **SUCCESS** on code commit `795a5d9ca4783bf6bb7a5444974872281d6be610`; run [46715745302](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46715745302), artifact ID `15524860255`. Artifact ZIP SHA-256: `6fc8165611e22fa992a6e4bc2339808e5c07780057e294828acb89d7a9004575`; Mod JAR SHA-256: `0d0fc1a8d4114c6e31e8c72bec966e36013109c79cca626e3c6f624b0675a1b6`; Sources JAR SHA-256: `548909f1560b47d7b05271772554f275fd79146193a24a0001a14aaa34e44642`. The downloaded ZIP, Sources JAR and compiled bytecode were inspected. The artifact contains the model-pose-derived segment 9/8 midpoint hand-off, one-tick sensing, the tick-8 release and the continued-opening recovery progress. This verifies compilation, packaging and artifact contents only; owner runtime approval is pending. Owner runtime acceptance remains pending.


## 32. Build #156 — body aim, tip-driven whip and end-of-tick release

The approach goal is now an inset lower-torso point inside the target AABB (40% of its height above the feet), not the outer side surface. The terminal-segment OBB contact test remains authoritative.

The wind-up now drives the actual distal tip backward by three average model-derived link lengths, then forward through the grip point and 1.5 blocks beyond it. The target and triangle continue to follow the same phase offsets. Pursuit/whip node speed increases are state-dependent; the owner-approved idle profile is intentionally preserved.

Release velocity is deferred until the target's own tick tail, with dedicated Player and Mob hooks, so Mob AI cannot overwrite it after release. The bounded hand-off timeout now releases with the normal outward/upward impulse rather than zero velocity. Client sync validation and wider finite OBB culling bounds address transient model disappearance.

See `TEST_REPORT_033_BODY_AIM_DEFERRED_THROW_WHIP_AND_RENDER_CULLING.md`. Build #156 compile/package status and owner runtime acceptance are recorded separately.


Build #157 GitHub Actions compile/package verification: **SUCCESS** on code commit `b5fe76ffe5fd3ae67d8bccbf1a2be04da7a47bc8`; run [46727602533](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46727602533), artifact ID `15532560360`. Artifact ZIP SHA-256: `4922e907614b5e48dd3c1398345853671c83f0eaf75b259373208150101c3911`; Mod JAR SHA-256: `03dba63552aef98664e100f7f9dcdf05ac5439643ddb9b43323b7c0d9d416317`; Sources JAR SHA-256: `c86f1c841312c14074b3ed494c80c72a3c65c08d22e77a62658f4b0f5391f167`. The downloaded artifact was extracted and inspected. The JAR contains the new `MobCaptureMixin` and registers it in `create_kraken.mixins.json`; `javap` confirms the deferred impulse helper, body-aim/whip methods and finite sync/culling code are compiled. This establishes compile/package and artifact contents only. Player/Mob runtime behavior and Mixin application remain pending owner testing.


## 33. Build #158–#162 — autonomous tentacle hunting pass

The standalone LivingEntity hunting prototype has received a focused behavior pass:

- Perception now uses line-of-sight rays from the tip and actual distal segment midpoints 9, 8 and 7, with bounded last-observed memory.
- The idle search covers a larger three-dimensional sweep; target assignment has a short commitment window; and the direct close-range approach motor ramps up smoothly.
- A still-living lost target can trigger a brief search around its frozen last-known position rather than immediate blind pursuit or instant return to idle.
- Capture begins only when the physical segment-9 tip OBB contacts the target; the already-established terminal links 8 and 7 then close around it.
- A cheap AABB reach rejection precedes the more expensive sensory rays.

These improvements preserve the XPBD chain solver, model-derived OBB collision geometry and current Player/Mob capture path. They do not implement a central Kraken body or real cooperative mounts. Most importantly, they do not yet make Sable/Aeronautics ships targetable: ship perception must still use physical SubLevel observations and a deliberately designed classification policy. The exact ship-scoring weights and thresholds are not approved in the project specification and must not be invented.

Builds #158–#162 all passed GitHub Actions compilation and packaging. See AI_START_HERE.md section 55 and TENTACLE_COMBAT_CAPTURE_BEHAVIOR.md section 24 for each run, artifact ID and SHA-256 digest. These CI results do not constitute Minecraft runtime acceptance.


## 34. Ship perception research boundary

The current Kraken module already has real physical contact with Sable `ServerSubLevel` objects: model-derived OBBs are checked against actual local plot block collision shapes, and contact impulses are applied to the rigid body at the real contact point. This is not equivalent to recognizing the object as a ship or acquiring it at a distance.

In-tree Aeronautics provides independent propulsion and lift evidence through its propeller actors and balloon system. Neither is a vessel-level identifier. The intended ship classifier must combine measured geometry, structural occupancy/connectivity, mass properties, motion, functional propulsion/lift and water relation. No one signal is sufficient, and valid unpowered or non-balloon vessels must remain possible candidates.

Exact feature extraction, source compatibility notes, negative examples and phased implementation are documented in `SHIP_PERCEPTION_RESEARCH.md`. The current AI remains LivingEntity-only until a separate physical-sublevel target contract and cooperative restraint controller are implemented. Do not fake ship capture through entity passenger logic or rigid-body freezing.
