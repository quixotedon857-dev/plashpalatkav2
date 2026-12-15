# WWII Plash-Palatka (Minecraft 1.20.1, Forge 47.x)

Adds the **Plash-Palatka**, a WWII Soviet Army hooded canvas rain cape worn in the chestplate slot.

## Item

| | |
|---|---|
| Name | Plash-Palatka (`plashpalatka:plash_palatka`) |
| Tooltip | *WWII Soviet Army standard-issue canvas rain cape.* |
| Armor | +2 (chest), 80 durability, repaired with leather |
| Recipe | Shapeless: 5 Leather + 2 Green Dye + 1 String |
| Creative tab | Combat |

## Worn model

A thin canvas cape over the shoulders and back. **Nothing hangs in front of the torso**, so it never clips through the chest (works with female-gender mods). The hood is folded down around the back of the neck, so the head and face stay uncovered. The back drape widens over the hips and tapers to a point with a small eyelet near the tip.

### Real cloth simulation (client side)

Almost everything is simulated cloth, not boxes. Each piece is a coarse grid of particles joined by distance constraints (Verlet integration), pinned along one edge to the body, and drawn as **one single sheet** with smooth per-vertex normals (no stacked layers, so nothing z-fights or flickers dark):

* **back drape** - hangs from the shoulders, trails behind you when you move
* **hood** - a funnel-shaped collar around the back of the neck, so it has real volume instead of lying flat
* **shoulder / upper-arm covers** - one per side, one garment with the back drape: the cape runs straight on into them along the same shoulder line and their back edges are welded tightly to the cape's sides. They reach forward over the front of the shoulder (with a lip that drops over the front of the deltoid) and down to the elbow, curling round the arm; the seam to the cape is also snapped shut every frame. The part over the top of the shoulder is pinned firm like thick canvas; only the part hanging down the arm moves, and it is heavier (more gravity, less wind) so it has weight instead of fluttering
* **drawstring** - the two hanging ends swing and rest against the chest

The cloth feels gravity and air drag, lags when you turn, hangs straight while you sneak, and collides with the torso, arms and legs. Tuning constants (`GRAVITY`, `DRAG_NORMAL`, `DAMPING`, ...) are at the top of `client/PlashPalatkaModel.java`.

### Compatibility note

Head, hat, arms and legs of the armor model contain fully transparent placeholder cubes instead of being empty. They are never drawn, but mods that read the cubes of an armor model (ragdolls, gore, dismemberment) get a normal-sized part to work with.

## Survival mechanics

| Mechanic | Behaviour |
|---|---|
| Weather protection | Wearing it where rain actually falls on you gives **Resistance I** (refreshed while it rains). |
| Storm hunger | Wearers take **no** storm hunger. Vanilla has no storm hunger, so the mod adds a small one for unprotected players standing in rain (see config). |
| Recon camouflage | **Sneaking** in forest, taiga or swamp biomes cuts mob detection range by **30%** (a x0.7 visibility multiplier, stacked on vanilla sneaking). |

### Config (`config/plashpalatka-common.toml`)

```toml
[survival]
stormHungerPenalty = true        # false = hunger stays 100% vanilla for everyone
stormExhaustionPerTick = 0.002   # ~1 hunger point per 100 s in rain without the cape
reconDetectionReduction = 0.3    # 0.3 = 30% shorter mob detection range
```

## Building

Requires JDK 17.

This project has no Gradle wrapper (`gradlew`). Add one first, either way:

* copy `gradlew`, `gradlew.bat` and the `gradle/` folder from the official Forge 1.20.1 MDK, or
* with Gradle installed, run `gradle wrapper --gradle-version 8.1.1`.

Then:

```
./gradlew build        # jar ends up in build/libs/plashpalatka-1.0.0.jar
./gradlew runClient    # launch a dev client with the mod
```

Drop the jar into the `mods` folder of a Forge 1.20.1 (47.x) install. `forge_version` in `gradle.properties` can be bumped to any 47.x release.

## Editing textures

`python3 tools/generate_textures.py` regenerates all three PNGs (needs Pillow). The `BOXES` table in that script must stay in sync with the `texOffs(...)` / `addBox(...)` calls in `client/PlashPalatkaModel.java`.

## Layout

```
src/main/java/com/example/plashpalatka/
  PlashPalatkaMod.java       mod entry, config + creative tab
  ModItems.java              registry
  PlashArmorMaterial.java    +2 armor, leather repair
  PlashPalatkaItem.java      tooltip, worn texture, custom model hook
  SurvivalEvents.java        rain Resistance, storm hunger, recon camouflage
  PlashConfig.java           config
  client/PlashPalatkaModel.java   3D poncho model
  client/ClientModEvents.java     model layer registration
src/main/resources/            mods.toml, lang, item model, textures, recipe, advancement
```


## Texture note (female-gender / armor-overlay mods)

The simulated cloth uses its own texture, `textures/models/armor/plash_palatka_cloth.png`. The armor texture `plash_palatka.png` holds only the collar band and neck strip and is otherwise transparent, so mods that re-use the armor texture for other body shapes (for example drawing chest armor on breasts) draw nothing instead of a slab of cloth.

The front of each shoulder has a tapered, loose drape: wide at the neck side, running diagonally down the front of the upper arm to a point on the outside, and tied along its outer edge to the shoulder cover so it is one piece of cloth.

## Dyeing

The cape is dyeable like leather armor: put it in a crafting grid with any dyes (several dyes mix), and wash the colour off in a water cauldron. The cape, hood, shoulder drapes, collar and inventory icon take the colour; the white drawstring, wooden buttons and leather straps keep their own. The undyed cape is the standard olive-khaki #6B6E58. The worn and icon textures are stored as neutral grey (an average pixel is 235/255) and tinted by the game, so `tools/generate_textures.py` converts the khaki painting to grey.
