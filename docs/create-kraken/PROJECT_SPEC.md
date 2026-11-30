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


## 22. Adaptive reach and target reassignment

Build #113 keeps the procedural idle baseline at full strength when no target is assigned, but reduces the idle-restoring spring to 12% during active target pursuit so the chain can lower toward Mobs instead of fighting its upright rest pose. BLOCKED navigation supplies no target steering while retrying the local route.

Candidate search is rooted at the tentacle anchor; candidates beyond 90% of physical chain reach are filtered. Target scoring prioritizes root-to-near-surface distance, with a smaller current-tip distance term and penalties near the physical reach limit. KrakenMind reevaluates all available target pairs every two ticks; current targets receive a modest retention bonus rather than unconditional reservation, while captured/thrown targets remain locked. One target per tentacle and one tentacle per target are retained inside an owner group. See `TEST_REPORT_027_ADAPTIVE_REACH_AND_TARGET_SELECTION.md`. Build #113 compile/package verification succeeded on code commit `3c392ab8f6a3932daf6440a26f85fa5736e9266e`; GitHub Actions run [46499082078](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46499082078), artifact ID `15416405855`. Runtime behavior remains pending owner testing.


## 23. Build #114 — terminal contact and free impulse throw

Build #114 supersedes the Build #113 point-distance capture trigger and the scripted throw path. The final three OBBs (model segment indices 7–9) are queried directly against a size-scaled expanded target AABB. Contact begins WRAPPING without waiting for the prior 0.12-link-length tip distance. The entity contact solver no longer repels the currently assigned target, but retains normal push response for other entities.

Player post-tick movement passes the desired grip-anchor displacement through collision-aware `Player.move`. The explicit controller context allows that displacement through the Entity Mixin. The Player path no longer shares the same-tick movement deduplication slot with ordinary movement. Position correction teleports are throttled to once every four ticks rather than every tick.

The fixed-duration `THROWN` movement controller is removed. The target receives one launch velocity at release (2.05 horizontal + 0.90 upward, plus capped measured segment_07 velocity) and is then governed by vanilla movement, gravity and block collision. Build #114 compile/package verification and owner runtime acceptance are pending. See `TEST_REPORT_028_CONTACT_CAPTURE_PLAYER_SYNC_AND_IMPULSE_THROW.md`.


## 24. Build #115 verification

Build #115 passed compile and packaging on source commit `503fe7b26830ef533efb6b8070592948f06186cb`; Actions run [46506603813](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46506603813), artifact ID `15419949320`. ZIP SHA-256: `077ce96367cad59b864ae8d6b7af4f4dfc033582a0db52486552da9924421da4`; mod JAR SHA-256: `bafd1230313831ae57e49d5e04f150607e5c3832241cd17a5f170220be87c6b2`; Sources JAR SHA-256: `3ab50e6717fecdbeb8e71493cc3924ee25cb7bb06f04b4d356aa2f06a81b82cf`. The downloaded archive and both JARs were inspected. Compilation/packaging is verified; contact capture, Player movement and impulse throw still require owner runtime approval.
