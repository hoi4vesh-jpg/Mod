# Farm Assistant (alpha.47)
Minecraft Java 1.20 Fabric client-only. F6 or G → ФЕРМА. Select crop and click Выделить ферму; right-click two opposite **soil** blocks, or jungle logs for cocoa. The ground rectangle may span levels, but cannot overlap another farm zone; 262144 cells maximum per zone. The plant above soil or adjacent cocoa pod belongs to its support cell. Pumpkin/melon planting reserves alternate X rows for fruit; existing attached stems are preserved. Left-click in zone edit removes a zone. Assign ordinary chests/barrels for harvest and for seed/tool supply separately (right click; left click removes). Protected warehouse chests are excluded. F6 exits edit and opens the menu. Start all farms or one crop, NumPad1 emergency stop. Settings: seed reserve, automatic till, one pass/continuous. The farmer checks water (square radius four, same/one above), light, soil and crop maturity. Crops may be skipped if resources, access or growth conditions are missing. No automatic water/torch placement or unrelated block modification. Farm movement avoids jumps onto farmland and disables sprint. Only plain known crop products are deposited; whole-stack transfers retain the seed reserve, no dropping. Item pickup follows nearby visible harvest drops; inaccessible drops are not guaranteed collected. Client state observed after actions, server corrections can occur. NBT inputs are not used except standard durability/enchantment-only hoes. Hotbar placement may change via normal SWAP clicks. Supply and output separate, validated generic handlers and inventory sync. Data: config/craft-assistant-farm.json and craft-assistant-farm.log. No concurrent crafting or storage. Live server validation required.

## alpha.48
Farm chests are reserved against warehouse sorting. F6 → Настройки → Отчёт фермы shows counts and reasons for skipped cells. Harvest capacity uses actual shared slots and expected secondary drops, conservative estimates for plain crops. The module attempts bounded navigation toward unloaded sections; inaccessible terrain is skipped and reported. All registered crop seeds are reserved, including those for zones not selected in the current job. Tagged drops remain untouched. Existing dry or dark crops are reported; dry planted crops may still grow. Single-pass completion with warnings pauses rather than falsely reporting full success.

## alpha.49
F6 → Мои зоны → click the zone name to resize in the world: arrow keys expand relative to view, PageUp/PageDown vertical, Shift shrinks and Ctrl changes five blocks. No overlap, invalid height or >262144 cells. F6 exits and saves each change. Farm chest interactions select a safe main hand and reject the learned pickaxe interface; an unexpected menu with an empty cursor is closed and the chest is cooled down. Crafting resource searches also skip farm chests. Manual movement pauses the farmer. Use the same emergency stop and logs as before.

## alpha.50
Harvest passes scan small nearby tiles, selecting visible targets before walking. Cut sites are grouped for pickup. A short local search accepts collection from the bank and temporarily skips inaccessible drops. If the player falls into water the farm surfaces and looks for a reachable exit through connected water.

F6 → select wheat, carrots, potatoes or beetroot → «Построить пашню 9×9». Right-click two opposite ground corners at the same height (coordinate differences 8 in both axes). The second click starts construction. The builder clears the soil layer and two blocks of headroom inside the footprint, preserves matching established beds, fills missing ground with ordinary dirt, and fills the central hole with one water source after preparing the floor. If needed it plugs a hole directly under the source. Four dirt pads carry torches, leaving 76 plantable cells. Bring dirt, a full water bucket, four ordinary torches, a hoe and tools appropriate to obstructing blocks. The required remaining quantities are shown on a resource pause. Containers, protected positions and other farm zones block construction. F6 lets you resume after supplying missing items, NumPad 1 stops the job. At completion the zone is registered. Start the selected crop from F6 with planting materials to sow it.

## alpha.51

F6 → select a crop → «Построить ферму». Mark the opposite corners of the entire area on one ground level. Each complete 9×9 module is separate and leaves one untouched block between its neighbors. A 19×9 area accommodates two modules. The builder budgets the materials in the main inventory against the existing terrain, prioritizes nearby affordable modules, and reports how many it will build. Every module uses four torches. Excavation and floor placement proceed in 3×3 patches. Once built, each module has its own saved planting pattern.

| Crop | Additional materials and layout |
| --- | --- |
| Wheat, carrots, potatoes, beetroot | Central water source, dirt, hoe |
| Pumpkin and melon | Central water source, dirt, hoe, alternating stem and fruit rows |
| Sugar cane | Four water sources and dirt beds directly adjacent to water |
| Sweet berries and bamboo | Dirt beds with aisles |
| Cactus | Sand beds with open space on all sides |
| Nether wart | Soul sand beds |
| Cocoa | Jungle logs above the dirt floor with access from the aisles |

The farm scans for ordinary dropped items during every pass, including when all plants are still growing. It keeps existing harvest chest rules. Separate build timing and pickup lines appear in the farm log.

## alpha.52

«Стоп» приостанавливает задачу или выделение. «Продолжить» возвращает к текущей работе в том же мире. «Сброс» очищает текущую задачу и выделение. Сохранённые зоны и сундуки удаляются через свои настройки.

При строительстве выдели два угла на уровне грунта. Планировщик сравнит направления рядов и покажет число посадочных мест, источников воды и факелов. Если прибавка до двух блоков по стороне улучшит плотность посадки, появится выбор между расширением и исходными границами. Работы начнутся после выбора. План учитывает уже установленные блоки и показывает, каких стройматериалов не хватает.

| Культура | Схема |
| --- | --- |
| Пшеница, морковь, картофель, свёкла | Колодцы с радиусом увлажнения до четырёх блоков и площадки для факелов |
| Тыква, арбуз | Чередование рядов стеблей и грядок для плодов |
| Тростник | Ряды по берегам проточных каналов |
| Бамбук | Длинные ряды с освещёнными проходами |
| Сладкие ягоды | Проходы, дубовые заборы в начале рядов и закрытые дубовые люки над кустами |
| Кактус | Песчаные посадочные места со свободными боками |
| Адский нарост | Песок душ без ирригации |
| Какао | Джунглевые брёвна с посадкой со стороны прохода |

Сбор любой культуры требует пригодную мотыгу в основной руке. Если мотыга закончится, мод проверит сундук инструментов и при необходимости остановится. Ягоды снимаются ПКМ при возрасте куста 2 или 3. Верхние секции тростника, бамбука и кактуса срезаются с сохранением основания.


## alpha.53

Esc в окне расширения сохраняет выделение и возвращает в меню фермы. Подбор проверяет и первый участок обхода. Строитель сообщает объём недостающих материалов в начале и делает доступные работы до первого действия, для которого нужен отсутствующий материал.
