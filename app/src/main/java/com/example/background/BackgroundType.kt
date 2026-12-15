package com.example.background

/**
 * Every animated backdrop the app can draw behind its screens.
 *
 * The first block is what the user can pick by hand. The seasonal block is only ever worn while
 * its [SeasonalEvent] runs, so it never shows in the picker and never comes out of the shuffle.
 */
enum class BackgroundType(
  val label: String,
) {
  CIRCLES("Circles"),
  RINGS("Rings"),
  SPACE("Space"),
  SHAPES("Shapes"),
  SNOW("Snow"),
  GRID("Grid"),
  PARTICLES("Particles"),
  LAVA("Lava lamp"),
  AURORA("Aurora"),
  FIREFLIES("Fireflies"),
  RAIN("Rain"),
  BOKEH("Bokeh"),
  SAKURA("Sakura"),
  CONSTELLATION("Constellation"),
  BUBBLES("Bubbles"),
  WAVES("Waves"),
  METEORS("Meteors"),
  EMBERS("Embers"),
  HEXAGONS("Hexagons"),
  CLOUDS("Clouds"),
  LEAVES("Leaves"),
  GALAXY("Galaxy"),
  FLOW("Flow"),
  LANTERNS("Lanterns"),
  SILK("Silk"),
  NEBULA("Nebula"),
  RIPPLES("Ripples"),
  NEON_PULSE("Neon pulse"),
  BUBBLE_POP("Bubble pop"),
  CRYSTAL_SHATTER("Crystal shatter"),
  GLASS_CRACK("Glass crack"),
  ELASTIC_MESH("Elastic mesh"),
  FROST_SPREAD("Frost spread"),
  WAVE_LINES("Wave lines"),
  MIRROR_SHARDS("Mirror shards"),
  STAR_NET("Star net"),
  TILE_FLIP("Tile flip"),
  MISTY_MOUNTAINS("Misty mountains"),
  MOONLIT_NIGHT("Moonlit night"),
  KOI_POND("Koi pond"),
  DRIFTING_PLANETS("Drifting planets"),
  CORAL_REEF("Coral reef"),
  PINE_AURORA("Pine night aurora"),
  SEA_OF_CLOUDS("Sea of clouds"),
  SHORELINE("Shoreline"),
  LOTUS_POND("Lotus pond"),
  NONE("None"),
  RANDOM("Random"),

  // Seasonal only
  HALLOWEEN("Halloween"),
  FIREWORKS("Fireworks"),
  WINTER("Winter lights"),
  DIWALI("Diwali"),
  HOLI("Holi"),
  ;

  val isSeasonal: Boolean get() = this in SEASONAL

  /** Reacts to a touch anywhere on the screen (a ripple, burst, pop or lightning bolt where the finger lands). */
  val hasClickEffect: Boolean get() = this == DIWALI || this in CLICK_FX

  companion object {
    val SEASONAL: Set<BackgroundType> = setOf(HALLOWEEN, FIREWORKS, WINTER, DIWALI, HOLI)

    /** Backdrops added after v1.0: they wear a "NEW" tag in the picker until the user taps them once. */
    val NEW_TYPES: Set<BackgroundType> = setOf(
      WAVES, METEORS, EMBERS, HEXAGONS, CLOUDS, LEAVES, GALAXY, FLOW, LANTERNS,
      SILK, NEBULA, RIPPLES, NEON_PULSE, BUBBLE_POP, CRYSTAL_SHATTER,
      GLASS_CRACK, ELASTIC_MESH, FROST_SPREAD, WAVE_LINES, MIRROR_SHARDS, STAR_NET, TILE_FLIP,
      MISTY_MOUNTAINS, MOONLIT_NIGHT, KOI_POND, DRIFTING_PLANETS, CORAL_REEF,
      PINE_AURORA, SEA_OF_CLOUDS, SHORELINE, LOTUS_POND,
    )

    /** Backdrops that answer every touch: shown together in their own "CLICK EFFECTS" section of the picker. */
    val CLICK_FX: List<BackgroundType> = listOf(
      BUBBLE_POP, NEON_PULSE, CRYSTAL_SHATTER,
      GLASS_CRACK, ELASTIC_MESH, FROST_SPREAD, WAVE_LINES, MIRROR_SHARDS, STAR_NET, TILE_FLIP,
    )

    /** Tiles of the picker, in display order. */
    val PICKABLE: List<BackgroundType> = entries.filter { it !in SEASONAL }

    /** What RANDOM may land on: anything that actually draws something. */
    val SHUFFLEABLE: List<BackgroundType> = PICKABLE.filter { it != NONE && it != RANDOM }
  }
}

/** How often RANDOM re-rolls. */
enum class RandomInterval(
  val label: String,
  val days: Int,
) {
  EACH_LAUNCH("On launch", 0),
  EVERY_DAY("Daily", 1),
  EVERY_3_DAYS("Every 3 days", 3),
}
