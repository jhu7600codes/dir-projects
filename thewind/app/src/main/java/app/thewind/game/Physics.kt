package app.thewind.game

/**
 * every physics knob in the game lives here so a physics patch (2.201) only touches this file.
 * units: the world is VIEW_H units tall (screen height), x grows to the right, y grows down.
 * time is in seconds, speeds in units/second.
 */
object Physics {
    // ---- world frame ----
    const val VIEW_H = 1000f
    const val GROUND_Y = 900f              // street level
    const val CAMERA_LEAD = 0.34f          // bag sits at this fraction of screen width
    const val CAMERA_FOLLOW = 3.2f         // how fast the camera catches up (1/s)

    // ---- the wind (your finger) ----
    // invisible joystick: touch anywhere, that's the center, drag away to steer the wind
    const val JOY_RADIUS = 120f            // invisible joystick: drag this far from where you touched = full wind
    const val JOY_DEAD = 0.12f             // the middle bit of the stick does nothing
    const val JOY_MAX = 470f               // wind at full stick
    const val JOY_RESPONSE = 6f            // how fast the wind follows the stick (1/s)
    const val TRACK_FOLLOW = 0.62f         // (old trackpad) wind speed per unit of finger speed
    const val TRACK_RESPONSE = 5.5f        // how fast the wind catches up to your finger (1/s)
    const val TRACK_SMOOTH = 14f           // smoothing of the finger speed (1/s), kills jitter
    const val TRACK_MIN_SPEED = 25f        // finger slower than this = holding still
    const val TRACK_GRIP = 1.9f            // the bag hugs the wind harder while your finger is down
    const val SWIPE_GAIN = 1f              // per mode multiplier base (bird, party etc. scale this)
    const val SWIPE_MIN_SPEED = 120f       // still used by a couple of mode checks
    const val WIND_MAX = 950f              // cap on how hard the wind can get
    const val WIND_FADE = 0.9f             // fade after you let go (1/s), lower = longer tail
    const val WIND_HOLD_FADE = 0.22f       // finger down but resting: the wind barely fades
    const val AMBIENT_BREEZE = 70f         // soft forward breeze so the city keeps coming

    // ---- the bag ----
    const val BAG_RADIUS = 34f
    const val BAG_DRAG = 1.9f              // how quickly the bag matches the wind (1/s)
    const val BAG_GRAVITY = 95f            // plastic is light: very gentle fall
    const val BAG_MAX_SPEED = 1500f
    const val FLUTTER_FORCE = 55f          // random wobble, keeps it alive and floaty
    const val FLUTTER_RATE = 1.7f          // how often the flutter changes direction (hz-ish)
    const val BAG_SPIN_DAMP = 2.5f

    // ---- light poles, hooks and the slingshot ----
    const val POLE_HEIGHT = 300f           // lamp head sits this far above the street
    const val POLE_SPACING_MIN = 620f
    const val POLE_SPACING_MAX = 1300f
    const val HOOK_RADIUS = 54f            // how close the bag has to drift to snag
    const val HOOK_MAX_SPEED = 900f        // faster than this and the bag just whips past
    const val HOOK_SWING_SPRING = 18f
    const val HOOK_SWING_DAMP = 3.5f
    const val HOOK_LENGTH = 40f
    const val HOOK_TIMEOUT = 6f            // the wind tears it loose after this many seconds
    const val HOOK_COOLDOWN = 0.6f         // can't re-hook the same pole right away
    const val SLINGSHOT_SPEED = 1350f      // the giant boost
    const val SLINGSHOT_WIND = 650f        // plus a big forward gust that fades out
    const val SLINGSHOT_LIFT = 0.28f       // a little upward kick so you don't faceplant
    const val UNHOOK_NUDGE = 260f          // swiping any other way just lets go

    // ---- gusts and weather ----
    const val GUST_INTERVAL_MIN = 5f
    const val GUST_INTERVAL_MAX = 12f
    const val GUST_STRENGTH = 260f
    const val GUST_DURATION = 1.6f
    const val RAIN_GRAVITY = 85f           // wet bag is heavier
    const val SNOW_GRAVITY = 35f
    const val STORM_GUST_MULT = 2.2f
    const val CLOUDY_GUST_MULT = 1.25f
    const val REAL_WIND_GUST_PER_KMH = 0.015f   // real outside wind speed makes gusts a bit stronger

    // ---- city fail states (daily) ----
    const val CEILING_WARN_Y = 170f        // planes up here, engines get loud
    const val CEILING_DEATH_Y = 55f        // sucked into the engine

    // ---- buildings ----
    const val BUILDING_GAP_MIN = 520f
    const val BUILDING_GAP_MAX = 1100f
    const val BUILDING_W_MIN = 180f
    const val BUILDING_W_MAX = 300f
    const val BUILDING_H_MIN = 130f
    const val BUILDING_H_MAX = 330f
    const val HOTEL_CHANCE = 0.14f
    const val HOTEL_H_MIN = 320f
    const val HOTEL_H_MAX = 420f
    const val SAFE_START = 1400f           // no buildings this close to the start
    const val BUILDING_BOUNCE = 0.45f      // hitting a building just bumps you off, this much speed comes back
    const val BUILDING_BUMP = 180f         // extra push away from the wall so you don't stick

    // ---- endless sky: light poles hang from heaven ----
    const val SKY_LAMP_MIN_Y = 260f        // highest a hanging lamp sits
    const val SKY_LAMP_MAX_Y = 640f        // lowest
    const val SKY_POLE_SPACING = 0.8f      // multiplier on POLE_SPACING_*
    const val SKY_FLOOR_Y = 1010f          // fall below this (into the cloud sea) and the run ends
    const val SKY_CEILING_Y = 40f          // heaven is soft: you bounce off it

    // ---- scoring ----
    const val SCORE_PER_UNIT = 0.01f       // 100 units = 1 meter-ish

    // ---- bird mode ----
    const val BIRD_DRAG = 3.4f
    const val BIRD_GRAVITY = 40f
    const val BIRD_SWIPE_GAIN = 1.25f
    const val BIRD_MAX_SPEED = 1100f
    const val BIRD_CATCH_RADIUS = 66f
    const val BIRD_LIVES = 3

    // ---- human mode ----
    const val FRAME_W = 300f
    const val FRAME_H = 220f
    const val FRAME_DRAG = 3.8f
    const val FRAME_SWIPE_GAIN = 0.8f
    const val SNAP_HOLD = 0.75f            // seconds the bag must stay framed
    const val BATTERY_DRAIN = 2.4f         // percent per second
    const val BATTERY_PER_PHOTO = 14f

    // ---- party modes ----
    const val PARTY_SHARED_WEIGHT = 0.65f  // how much of a player's swipe goes into the shared wind
    const val PARTY_PERSONAL_WEIGHT = 0.6f // how much pushes only their own bag
    const val PARTY_WANDER = 90f           // bags drift on their own when the wind is light
    const val PARTY_LIGHT_WIND = 160f
    const val MANAGER_GAIN = 1.2f
    const val PARTY_ROUND_SECONDS = 90f

    // ---- trian ----
    const val TRIAN_ROLL_EVERY = 10f       // seconds between rolls
    const val TRIAN_CHANCE = 0.025f        // per roll, so roughly once every ~7 minutes of flight
    const val TRIAN_RADIUS = 46f
    const val TRIAN_DRIFT = 60f

    // ---- boss fights: gd style vehicles in an auto-scrolling arena ----
    const val FIGHT_TOP = 130f             // ceiling of the arena
    const val FIGHT_BOTTOM = 870f          // floor of the arena
    const val FIGHT_SPEED = 560f           // auto scroll speed (units/s)
    const val FIGHT_SPEED_FINAL = 640f     // the last boss is faster
    const val FIGHT_HEARTS = 3
    const val ENDLESS_SPEED = 500f         // endless fight: starts calm...
    const val ENDLESS_SPEED_MAX = 700f     // ...and slowly gets here
    const val ENDLESS_RAMP = 0.0025f       // speed gained per unit flown
    const val ENDLESS_ORB_BONUS = 10       // endless fight: each orb of light is worth this many meters
    const val FIGHT_INVULN = 1.7f          // seconds of blinking after a hit
    const val DART_SLOPE = 1f              // dart: a gd wave. 45 degrees up while held, 45 down when not
    const val FAN_LIFT = 2600f             // fan: lift while held
    const val FAN_GRAVITY = 1900f          // fan: fall when not held
    const val FAN_MAX_VY = 720f
    const val BOUNCY_GRAVITY = 3600f       // bouncy ball (gd robot): tap to jump, hold to jump higher
    const val BOUNCY_JUMP = 760f
    const val BOUNCY_HOLD = 2600f
    const val BOUNCY_HOLD_TIME = 0.22f
    const val VOLLEY_GRAVITY = 3400f       // volley (gd ball): rolls, tap flips it to the other side
    const val VOLLEY_COYOTE = 0.09f        // a tap just after leaving the ground still flips
    const val LEAF_GRAVITY = 1800f         // leaf (gd swing): tap flips which way it falls
    const val LEAF_MAX_VY = 560f
    const val ORB_RADIUS = 34f             // god's light, fly through it to hurt the boss

    // ---- clock ----
    const val GAME_SECONDS_PER_HOUR = 18f  // one in-game hour = 18 real seconds, a 36h day ~ 11 min
}
