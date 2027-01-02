package adris.altoclef.util.helpers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

// the buddy's fork: numbers the drills set per block, a block per value (steering entry 13, 4 Nov 2026: the strategies work
// better, their numbers still want tuning). the rig's drillrun.py writes the queue line's TUNE_* values into
// tuning.properties in the game directory before each run ("buddy_leash=5"); read again when the file changes, looked at
// once a second. no file, or no such key: DEFAULTS, then the caller's fallback, as on every real buddy
public final class Tuning {
    // the code defaults: what every control arm of the A/B blocks carried on 7 Nov 2026 (the brief's repair 2), so a queue
    // line names only what an arm changes and a real buddy plays what the drills measured. a key changes here only when its
    // A/B block confirms it (or at the maintainer's word)
    public static final java.util.Map<String, Double> DEFAULTS = java.util.Map.ofEntries(
            java.util.Map.entry("brew_box", 2.0),
            // (the route through the nether, the maintainer's word, 8 Nov 2026, steering 118 to 120: an order of blaze rods plays
            // it by default, RouteRules. the trade first, then the cream and the wart on their errand, then the blazes)
            java.util.Map.entry("brew_errand", 1.0),
            java.util.Map.entry("calm_reach", 4.5),
            java.util.Map.entry("cream_down", 6.0),
            java.util.Map.entry("cream_up", 12.0),
            java.util.Map.entry("cream_wild", 1.0),
            java.util.Map.entry("fireproof_camp", 1.0),
            java.util.Map.entry("fireproof_side", 1.0),
            // (on by his word, 9 Nov 2026: a restart of the chunk search keeps what it explored through a fight; the A/B block
            // realfort-pair-keep ended inconclusive on the spawner seen, its side numbers all the same way. ChunkCommitRules)
            java.util.Map.entry("chunk_search_keep", 1.0),
            // (the route, steering 118: the fire resistance trade before the fortress)
            java.util.Map.entry("fr_trade", 1.0),
            // (confirmed 8 Nov 2026, realfort-pair-tsure2 at look 2: a potion 17 against 30 of 59 pairs, z 2.84)
            java.util.Map.entry("fr_trade_biome", 1.0),
            // (the maintainer's word, 8 Nov 2026: by one piglin about 6 s an ingot, so the 64 gold of the trade fit its cap)
            java.util.Map.entry("fr_trade_stay", 1.0),
            // (route jar 5, 9 Nov 2026: with a ghast in sight, or seen in the last 3 s, no standing on a bridge or rim over a
            // deadly drop: back to solid ground with room, and a crossing over more than ghast_deep_drop blocks of air waits as
            // one over the sea, GhastShelterChain; 0 the old shelter)
            java.util.Map.entry("ghast_bridge", 1.0),
            java.util.Map.entry("ghast_deep_drop", 10.0),
            // (route jar 2, 8 Nov 2026: a ghast's ball punched back only from this far
            // (blocks, our copy's gap); the punches that burst on the buddy came at 2.6 to 3.1, none of those at 3.3 or more)
            java.util.Map.entry("ghast_punch_min", 3.3),
            // (route jar 2: the heal in cover builds the pillbox only within its leash; out of it the build's walk and the run took
            // turns about 40 times in 3.7 minutes with no rod, route jar 1 run 2)
            java.util.Map.entry("heal_build_near", 1.0),
            java.util.Map.entry("lure_cap", 120.0),
            // (route jar 2: a lure ends after four looks in a row that no blaze saw; a blaze within 3.3 with its body in view is
            // fought, never let go by the buddy's leash)
            java.util.Map.entry("lure_blind", 4.0),
            java.util.Map.entry("lure_keep_reach", 3.3),
            // (route jar 3, 8 Nov 2026, each a switch back to route jar 2's way: the nether's path prices the nodes beside a
            // lava pool; a pillbox block with nothing to go against is left out at once; no pillbox whose build nearly every
            // spawn eye sees (the far box, else the open camp); a run starts no bite with a wither skeleton within 14, turns to
            // fight when it doubles back 8 with a melee foe on its heels, and passes a corner with a wither skeleton by it)
            java.util.Map.entry("nether_lava_edges", 1.0),
            // (route jar 5: the no-face check only at the block's stand with its chunks loaded, and the box's clock from its
            // cell; 0 route jar 4's way, the check before the walk and the clock from the plan)
            java.util.Map.entry("pillbox_at_cell", 1.0),
            java.util.Map.entry("pillbox_no_face", 1.0),
            java.util.Map.entry("pillbox_open_skip", 1.0),
            java.util.Map.entry("piglin_grudge", 1.0),
            // (the route's own pieces, steering 118 to 120, each a switch an A/B arm may turn off for one phase: the brew shut
            // in the fight's pillbox, a magma cube taken along on the trade's search, the way out through a portal after the
            // rods, any fire resistance potion kept for the blazes while the cream and the wart are fetched, and the trade
            // until the gold is gone or a dead end)
            java.util.Map.entry("route_brew_pillbox", 1.0),
            java.util.Map.entry("route_cream_trade", 1.0),
            // (route jar 2, each a switch back to route jar 1's way: the errand fetching the wart and the cream both and looking
            // for them till a dead end; the potion kept through phase 4 for the spawner fight, gone at once in lava or burning
            // with the health falling; the fire-proof camp in phase 4 while the potion is kept)
            java.util.Map.entry("route_errand", 1.0),
            // (route jar 6, 9 Nov 2026: the errand's dead end counts only time within 80 of the spawner, 0 from the spawner
            // known anywhere; the errand walks to the wart it knows and breaks it itself, given up only when its stand is not
            // reached, 0 the mining task and the 90 s clock; the cube held is hunted by a kill task of its own id, 0 one rule
            // kept across cubes. RouteRules)
            java.util.Map.entry("route_errand_near", 80.0),
            java.util.Map.entry("route_wart_walk", 1.0),
            java.util.Map.entry("route_cube_id", 1.0),
            // (route jar 7, 9 Nov 2026: the errand's cube hunt takes a cube of size 2 alone within 6 with the buddy at 14 hp
            // or more, 0 any cube; the trade walks off a magma cube within 6, 0 it stands; the last 3 of the stand's stone
            // never go into a box while no stand is made, 0 cobblestone first; the hiding place goes in and out by one
            // range, 20, 0 in by 32; a potion thrown by lava is fetched from a cell with no lava beside it, 0 given up; the
            // splash potion thrown over the mob defense when the way's rule lets it go burning, 0 by the rods task alone.
            // RouteRules, BlazeFightRules, ItemPickupRules, FireResTrade.burnThrow)
            java.util.Map.entry("route_cube_alone", 6.0),
            // (a fix of 21 Nov 2026, heel-151 r4) the errand's cube hunt picks and holds no cube with a skeleton or a wither skeleton
            // within 12 of the buddy or of the cube, RouteRules.cubeFoeWhy
            java.util.Map.entry("route_cube_foe", 12.0),
            java.util.Map.entry("route_trade_cube", 6.0),
            // (11 Nov 2026, a fix: a piglin with a magma cube within the cube distance and its clear margin is passed over, as one
            // by a hoglin; the walk to it and the walk off the cubes took turns 146 times in seven minutes, FireResTrade.cubeNear)
            java.util.Map.entry("route_trade_cube_pick", 1.0),
            java.util.Map.entry("brew_keep_stone", 3.0),
            java.util.Map.entry("hide_one_range", 1.0),
            java.util.Map.entry("route_potion_edge", 1.0),
            java.util.Map.entry("route_way_throw", 1.0),
            // (route jar 8, 9 Nov 2026: the errand takes a wart within 150 of the spawner (of the buddy with none known), 0 at
            // any distance; the errand's dead end counted in game time each tick while it is the order, whoever has the tick,
            // 0 by its own ticks; the rings round the spawner from 32 out, 16 apart, 0 from 20, 20 apart; in phase 3 no camp,
            // hiding place or chase at the spawner, a blaze with a line on the buddy walked away from and one within 3.3 hit,
            // 0 the fight as at the camp; a ghast that sends the buddy into cover again within 30 s of a release doubles the
            // wait out of its sight, 0 ten seconds each time; a cube hunted only with a walk to its stand, 0 any. RouteRules,
            // GhastCover, CubeWay)
            java.util.Map.entry("route_wart_near", 150.0),
            java.util.Map.entry("route_errand_clock", 1.0),
            java.util.Map.entry("route_ring_out", 32.0),
            java.util.Map.entry("route_errand_away", 1.0),
            // (route jar 12, row L37: the ring points in a zone walked away from are passed over, RouteRules.noteAway)
            java.util.Map.entry("route_away_zone", 1.0),
            // (10 Nov 2026, a fix: a roof row block whose click has no face in sight steps to its cell's middle first,
            // BlazePillboxTask; the brew box's roof over the stand's cell)
            java.util.Map.entry("roof_face_step", 1.0),
            // (10 Nov 2026, a fix: a brew box in the fight's pillbox opens its own look out again and the buddy stays in the
            // pillbox, BrewBoxTask; it broke another wall and the lure aimed at the walled look out, look 40)
            java.util.Map.entry("brew_open_lookout", 1.0),
            // (10 Nov 2026, a fix: before the stand's screen opens, the brew's things leave the bag's slots 9 to 12, which
            // that screen reads as armour, BrewRules.hiddenMove)
            java.util.Map.entry("brew_hidden_out", 1.0),
            // (10 Nov 2026, a fix: the standing pillbox's stamp kept fresh by a fight while the buddy stands in it, CombatBrain)
            java.util.Map.entry("box_stamp_fight", 1.0),
            // (10 Nov 2026, a fix: a chunk search kept across an interruption tries its queued chunks again, ChunkSearchTask)
            java.util.Map.entry("chunk_search_requeue", 1.0),
            // (11 Nov 2026, test slijm confirmed on cascade: a slime ball in the bag stands for the brew's cream, phase 3 fetches
            // the wart alone, SlimeCream; phase 3 passed with the ball 40 of 60 pairs, without 11)
            java.util.Map.entry("route_slime_cream", 1.0),
            // (11 Nov 2026, a fix: past phase 3 a burn with a blaze within 24 lets the kept potion go off the spawner's ten
            // blocks too, RouteRules.wayBlazeLetGo)
            java.util.Map.entry("route_way_blaze", 1.0),
            // (11 Nov 2026, a fix: the brew's wart, cream, slime ball and redstone are never thrown out to make room,
            // CollectBlazeRodsTask; potion_room let a potion push them out of a full bag after the trade)
            java.util.Map.entry("brew_keep", 1.0),
            // (route jar 13, 9 Nov 2026: chunks the explore's rings failed to reach twice are passed over, ExploreProcess.Unreachable)
            java.util.Map.entry("explore_ban", 1.0),
            java.util.Map.entry("ghast_wait_double", 1.0),
            java.util.Map.entry("route_cube_way", 1.0),
            java.util.Map.entry("route_exit", 1.0),
            // (11 Nov 2026, a fix: with the order's rods in the bag the exit comes before the camp, the fight and the pickups,
            // its cap counts its own ticks, a walk with no progress tries the portal's surroundings and then the next portal, and
            // a give-up stops the walk; phase 7 lost 10 of 30 runs at the spawner, RouteRules.exitFirstOn)
            java.util.Map.entry("route_exit_first", 1.0),
            // (11 Nov 2026, a fix: two rods under the potion with the brew's kit, the brew comes before the hiding place and the
            // chase; 4 of phase 4's 30 deaths had two rods or more under the potion and no brew begun, RouteRules.brewFirstOn)
            java.util.Map.entry("route_brew_first", 1.0),
            // (11 Nov 2026, a fix: a walk onto the spawner's top that comes no closer in 20 s walks to within the camp's radius
            // of it, RouteRules.campNearOn; look 51 and H-nopath)
            java.util.Map.entry("camp_near", 1.0),
            // (a fix, 12 Nov 2026: a corner camp the walk comes no closer to in 30 s is dropped and shut out, look 65)
            java.util.Map.entry("camp_corner_giveup", 1.0),
            // (a fix, 12 Nov 2026: the walk to a wart has more time the farther it starts, RouteRules.wartWalkCapS; look 66)
            java.util.Map.entry("wart_walk_scale", 1.0),
            // (12 Nov 2026, from the wartver block, phase 3 passed A 34, B 44 of 60 pairs: a dead end with the wart still wanted
            // first begins the far pass, RouteRules.wartFarOn)
            java.util.Map.entry("route_wart_far", 1.0),
            // (fixes of 12 Nov 2026: the brew's cream lost only once it stays lost 5 s, the trade's search goes on out past a
            // biome with no piglins and gives a far point its time, a hoglin bars a piglin only by its distance to the piglin)
            java.util.Map.entry("brew_cream_grace", 1.0),
            java.util.Map.entry("trade_search_out", 1.0),
            java.util.Map.entry("trade_search_wastes", 1.0),
            // (a fix of 12 Nov 2026: the brew box lets the fight in for a living thing inside, not an item lying there)
            java.util.Map.entry("box_living_only", 1.0),
            // (a fix of 13 Nov 2026: the ghast shelter takes no cover within 3 blocks of the one held, look 73)
            java.util.Map.entry("ghast_cover_near_stay", 1.0),
            // (a fix of 21 Nov 2026, heel-150-mc1 r4: the ghast shelter gives up a walk to cover that gets no half block closer in
            // 5 s; one with no path held the buddy 20 s in a blaze spawner's fire, GhastShelterChain)
            java.util.Map.entry("ghast_walk_stuck", 1.0),
            // (11 Dec 2026, a fix of ghast_walk_stuck) a movement of the cover walk's path done counts as getting closer
            // (GhastShelterChain.pathStep): a path that first led away was given up after 5 s, back onto the rim (look 256)
            java.util.Map.entry("ghast_walk_path", 1.0),
            // (fixes of 13 Nov 2026, route-58's phase 2: no punch of a ghast's ball with a zombified piglin by its way back; the
            // trade's search rings start on the side away from the start, and wastes are looked for 16 and 32 above and below too)
            java.util.Map.entry("ghast_punch_zp_guard", 1.0),
            // (20 Dec 2026, a fix, on since its smoke) a ghast's ball is punched along the way to its ghast: the look was held on the ball's
            // feet, and a punched ball flies along the look, 4 to 17 degrees wide; the guard on zombified piglins tests that look too
            // (PunchAim). Smoke ghastslag4 against ghastslag3-uit, 16 summoned ghasts each: 21 of 25 balls within 3 degrees (without:
            // 1 of 5), all 25 aimed (the first smoke left 10 on narrow stands unaimed), 34.8 hp lost against 83.2, none dead against
            // one. A fifth of the balls killed its ghast
            java.util.Map.entry("ghast_punch_aim", 1.0),
            java.util.Map.entry("trade_search_onward", 1.0),
            java.util.Map.entry("trade_wastes_heights", 1.0),
            // (13 Nov 2026, off: in the fire-proof camp one wither skeleton by a blaze or by the buddy keeps the chase off,
            // BlazeFight.scan; the A/B block witherwacht)
            java.util.Map.entry("fireproof_wither_one", 0.0),
            // (13 Nov 2026, off: with 2 or 3 wither skeletons near at 14 hp or more, the fight from a cell they cannot enter, a
            // 2-high gap found or dug, instead of the run; its knobs wither_gap_hp, wither_gap_leave_hp, wither_gap_search and
            // the rest have their fallbacks in WitherGapRules)
            java.util.Map.entry("wither_gap", 0.0),
            // (13 Nov 2026, on: a line only, whether a plain walk reaches a stand under a blaze the chase found no path to)
            java.util.Map.entry("blaze_way_log", 1.0),
            // (a fix of 13 Nov 2026: a branch mine's baritone mine takes only ores in its band, BranchMineTask)
            java.util.Map.entry("mine_band_ores", 1.0),
            // (a fix of 13 Nov 2026: the gold batch's furnace goes back in the bag, CollectGoldIngotTask)
            java.util.Map.entry("gold_furnace_back", 1.0),
            // (13 Nov 2026, off: a blaze walked to by a stand on the ground under it, not the blaze in the air; GetToEntityTask,
            // the A/B block standplek)
            java.util.Map.entry("blaze_stand_goal", 0.0),
            // (a fix of 13 Nov 2026: the food run's climb reads the height again where it stands, SurfaceFoodTask)
            java.util.Map.entry("food_climb_again", 1.0),
            // (fixes of 13 Nov 2026, the read of M3.3's smoke 5: one food trip for the rest of the phase, cooked in one batch, and
            // the night in the mine instead of a hole at the surface (the buddy's Alto and Obtain); a full bag throws cinnabar,
            // sulfur, clay, bone and raw copper first (GarbageRules.junkFirst); a bed, furnace, smoker or crafting table is never
            // thrown, the furnace, smoker or table a smelt or craft put down goes back in the bag (StationsBack), and the food is
            // cooked in the bag's furnace rather than a smoker made of it; a witch is no melee fight, a run out of its range
            // (CombatCommit), and the poison still to come counts with the burn (DangerShadow); the tunnel of its own keeps the
            // tick on ice or open water for its whole time (BranchMineTask))
            java.util.Map.entry("food_one_trip", 1.0),
            java.util.Map.entry("bag_junk_first", 1.0),
            java.util.Map.entry("bag_keep_stations", 1.0),
            java.util.Map.entry("witch_no_melee", 1.0),
            java.util.Map.entry("ice_start_tunnel_hold", 1.0),
            // (fixes of 13 Nov 2026, route-60 and route-61's phase 2: with no fire resistance the trade walks off the blazes and
            // never into the blaze camp, TradeBlazeZones; wastes come into view give the search 120 s more before the bound; no
            // punch of a ghast's ball with a zombified piglin within 6 of the buddy or the ball)
            java.util.Map.entry("trade_blaze_off", 1.0),
            java.util.Map.entry("trade_wastes_grace", 120.0),
            java.util.Map.entry("ghast_punch_zp_near", 6.0),
            // (fixes of 13 Nov 2026, phase 7's six stalls with 9 rods: the way into a portal the tracker knows gets the kept
            // walk's stall rule, its frame passed over; the exit's cap only once no walk came closer in 120 s, twice the cap at most)
            java.util.Map.entry("exit_tracked_stall", 1.0),
            java.util.Map.entry("exit_cap_progress", 1.0),
            // (fixes of 13 Nov 2026, test heel's first six deaths in the overworld, all within 30 game minutes of an empty bag: the
            // buddy's night shelter digs in two deep where the buddy stands, every full block in the bag counted for the walls and
            // the top (the buddy's ObtainSafe); unarmed, a run with no room puts a block between the buddy and the mob or digs
            // down, and is a fight only with nothing to do that with (CombatCommit, CornerWallTask))
            java.util.Map.entry("shelter_dig_here", 1.0),
            java.util.Map.entry("unarmed_no_corner_fight", 1.0),
            // (fixes of 13 Nov 2026, test heel's five skeleton deaths in the overworld, a block between in the bag every time: under
            // skel_cover_hp (18) with a skeleton, stray, bogged or parched in sight within skel_cover_range (16), a block between or
            // two down, the meal and the regen there, and no run from their arrows; a walk up to one only at skel_close_hp (16) or
            // more, with a sword, armour on and no second one in sight (SkelCover, SkelCoverTask, CombatCommit); the nether's rules
            // unchanged)
            java.util.Map.entry("skel_cover", 1.0),
            java.util.Map.entry("skel_close_rule", 1.0),
            // (fixes of 14 Nov 2026, test heel's 23 skeleton deaths since the cover, mostly early with no armour at night: the cover
            // digs in first, two down with the top shut, a pillbox from the bag where the ground will not dig, a hole with no top
            // failed, an arrow in cover the next block or the dig; out of cover at full hp, or at the line with no line for 5 s,
            // the stall only into no line; off the ground a second (in water) no cover; the dug-in cover in place of the low hp,
            // crowd and unarmed runs with melee mobs about too, and a run under the line that takes an arrow digs in where it
            // stands (SkelCover, SkelCoverTask, CornerWallTask, CombatCommit, CombatBrain))
            java.util.Map.entry("skel_cover_dig_first", 1.0),
            java.util.Map.entry("skel_cover_hold", 1.0),
            java.util.Map.entry("skel_cover_wet_fail", 1.0),
            java.util.Map.entry("skel_cover_over_runs", 1.0),
            // (fixes of 13 Nov 2026, test heel's night deaths, two stalls of five minutes at full hp with blocks in the bag and one
            // bare-handed fight: the night shelter's dig with no block dug in 15 s shuts the buddy in on the spot from the bag,
            // the breaker's clock kept for the spot (the buddy's ObtainSafe); while a meal is under way the buddy's own steps leave
            // the hotbar alone, and a bite cut off five times in 10 s backs off 3 s (the buddy's ObtainSteps and Work, FoodChain);
            // unarmed, the chased-too-long turn puts up the cornered run's wall instead of the fight (CombatCommit))
            java.util.Map.entry("shelter_dig_clock", 1.0),
            java.util.Map.entry("meal_hand_hold", 1.0),
            java.util.Map.entry("unarmed_no_chase_fight", 1.0),
            // (fixes of 13 Nov 2026, test heel's whole-game run, 45 minutes in a flooded cave at y 54 to 62 for copper at 48: in
            // water under a roof a branch mine first gets out of the water to the nearest dry cell, as in open water, and the
            // place watch fired three times in ten game minutes at one spot gives up the depth there, BranchMineTask; a route
            // piece that failed waits ten minutes while the phase's next piece goes on, the buddy's ObtainRoute)
            java.util.Map.entry("mine_water_roof", 1.0),
            java.util.Map.entry("kit_failed_skip", 1.0),
            // (fixes of 13 Nov 2026, test heel's night shelter, three stalls and a death, read for the buddy's ObtainSafe: a dig that
            // stops short on open ground (snow and no shovel) shuts the buddy in on the spot, walls first, past a cell that will not
            // shut; with the walls up and no top to be had, a block on a wall from the top of a jump and the top against it; the
            // placer clicks on a one-layer snow or short grass in the cell, and gives a cell up after 5 s aimed with no block in it;
            // a furnace or a chest is no face to shut the top against, for the shelter as for the placer, and no dig down after all
            // where the dig cannot run (five silent minutes beside a furnace))
            java.util.Map.entry("shelter_refused_walls", 1.0),
            java.util.Map.entry("shelter_jump_top", 1.0),
            java.util.Map.entry("place_into_replaceable", 1.0),
            java.util.Map.entry("place_click_clock", 1.0),
            java.util.Map.entry("shelter_place_face", 1.0),
            // (fixes of 13 Nov 2026, the test heel's armour and gold read: logs and planks in the bag burn in the furnace past the
            // wood the task under way still crafts from, and a fuel trip a few smelts short or with no coal ore near fetches logs,
            // not a coal mine (WoodFuel, CollectFuelTask); the wooden pickaxe a task wants is a stone one with three stone in the bag
            // (SatisfyMiningRequirementTask); a branch mine that leaves its band twice at one place keeps a tunnel of its own there,
            // and the place watch's second fire gives the depth up; a mine below 0 starts wherever the buddy is between y -48 and 0
            // after a drift or a fall (BranchMineTask); a creeper step with no safe heading puts a block between or digs one down,
            // and the aura hits a mob in reach while the buddy stands (CreeperStepTask, CornerWallTask, MobDefenseChain))
            java.util.Map.entry("wood_fuel", 1.0),
            java.util.Map.entry("stone_pick_first", 1.0),
            java.util.Map.entry("mine_own_pit", 1.0),
            java.util.Map.entry("gold_wide_band", 1.0),
            java.util.Map.entry("creeper_no_heading_block", 1.0),
            // (a fix of 13 Nov 2026, test heel's flooded cave, a kit piece's mine stalled on a ledge for each piece and try: a
            // branch mine that starts or runs within 24 blocks of where a mine gave its depth up in the last 30 game minutes first
            // leaves it 48 blocks by baritone's goal path, three ways at most; the way down through the open that gets nowhere
            // three times within ten blocks counts as a fire of the place watch; a fire leaves a walk along under way going,
            // BranchMineTask)
            java.util.Map.entry("mine_leave_given_up", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's branch mine for iron at y 16, an underground pool at y 22 inside
            // its band: the walk out of water under a roof and the staircase's step back into it took turns about once a second,
            // in laps of 60 to 75 s that no watch saw: a walk-out that starts where the last one began or ended, or by the last
            // dry cell, is counted by place, kept over a task made anew, and the third within ten blocks counts as a fire of the
            // place watch, so the second such fire gives the depth up and the mine leaves 48 blocks; the staircase's and the
            // tunnel's step keeps a block from the water cell walked out of and takes a way into the open before one into water;
            // a dry cell not reached in time is passed over for a game minute, BranchMineTask, MineLeave)
            java.util.Map.entry("mine_water_streak", 1.0),
            // (his word, 14 Nov 2026, the test heel's gold: the gold mine (and the slime dig at its height) digs poke holes off its
            // tunnel, a 1x1 hole 4 deep each side at head height every 4 steps, dug standing, legs 12 apart, out of caves; for gold
            // the band it stays in is -28 to -4; its rock goes to an iron pickaxe the kit can spare, BranchMineTask, PokeMineTask,
            // ToolPick)
            java.util.Map.entry("gold_poke_shafts", 1.0),
            java.util.Map.entry("gold_band_core", 1.0),
            java.util.Map.entry("gold_rock_iron", 1.0),
            // (fixes of 13 Nov 2026, test heel's night start with an empty bag on grass over stone, read for the buddy's ObtainSafe:
            // with fewer than 5 blocks to build with, no shooter close and no dig here, the night shelter first breaks up to 6
            // surface cells of grass or dirt within 3 blocks by hand and picks the dirt up; ground counts as dug for the shelter only
            // with a tool that takes it out (stone only with a pickaxe), so no site of stone is walked to with an empty hand; with
            // an empty bag and a cell that will not shut, a cell within 16 where two of ground come out by hand, and the buddy
            // digs in there and shuts the top with the dug block)
            java.util.Map.entry("shelter_blocks_first", 1.0),
            java.util.Map.entry("shelter_tool_dig", 1.0),
            java.util.Map.entry("shelter_hand_dig", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's night shelter, a cell that would not shut with 12 logs and an
            // axe and a wait half shut for good: once the three tries elsewhere are spent the dig-in by hand is the way out with
            // blocks in the bag too, and a try elsewhere that leaves the feet where they were keeps the shut-in on the spot, so the
            // other walls and the top still go up round the cell that will not shut, the buddy's ObtainSafe and DigIn)
            java.util.Map.entry("shelter_stuck_way_out", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's night shelter on a bare start in a forest's canopy, oak leaves
            // at y 75 and the floor 5 to 9 below, "shut but for 8 cells" with no block in the bag till a phantom and spiders drove
            // the buddy down: on leaves or a log, or more than four over the ground under the feet, the night shelter walks down to
            // the nearest ground first; its sites are measured from the ground under the feet, and with no block in the bag and
            // nothing under the feet to dig there is no shut-in on the spot, the buddy's ObtainSafe and DigIn)
            java.util.Map.entry("shelter_down_from_tree", 1.0),
            // (fixes of 14 Nov 2026, two live looks at whole runs from a bare start, the test heel: M3's kit lost on the way and no
            // sticks deep down)
            // standing in water with no empty bottle (or bucket) in the bag, the fill's own branch is skipped, so the bottles'
            // table walk and craft run to their end: it flipped every 3 s between "in it" and "getting bottle", 102 table walks
            // begun in 6 minutes, CollectBucketLiquidTask
            java.util.Map.entry("bottle_in_water_fix", 1.0),
            // a crafting table a craft put down goes back in the bag when the craft is cut (a fight, the chain took over, the
            // parent moved on), not only when it is done; while a fight holds the craft the table waits, and one that cannot be
            // broken at once is fetched within 32 blocks for five game minutes when the bag has none, CraftInTableTask, StationsBack
            java.util.Map.entry("table_back_on_cut", 1.0),
            // a full bag throws natural junk first (moss, calcite, basalt, tuff, diorite, flowers, seeds...) and no kit item
            // (tools, the bucket, glass, bottles, wood, sticks, food, gold, obsidian, the brew's makings) while anything else
            // may go; an iron or better pickaxe is never the worse of two tools. it threw the glass and the bucket with moss and
            // basalt in the bag, GarbageRules, StorageHelper (bag_junk_first, of 13 Nov, keeps its own tier ahead of these)
            java.util.Map.entry("bag_kit_last", 1.0),
            // the furnace burns no wood under a reserve of 3 planks (a log) and 2 sticks' worth; a branch mine makes sticks while
            // the bag has the wood for them past that reserve, and the next pickaxe (iron from 3 ingots, else stone) while the
            // last one above wood is still good for the last of its uses, WoodFuel, StickReserve, BranchMineTask
            java.util.Map.entry("stick_reserve", 1.0),
            // under a roof with the log more than 16 above the feet, a timed-out search to it strikes no tree: up to the surface
            // first (baritone's goal of the sky's height over the column, which takes the way it came, digs or pillars), and
            // three trees given up in a row with no log mined is "logs out of reach from here" and the same climb; a tree's ban
            // that ends is one line, MineAndCollectTask, LogReach, Bans
            java.util.Map.entry("log_far_surface", 1.0),
            // the buddy's route (ObtainRoute): before the portal a crafting table while none is in the bag and less than 4 planks
            // of wood, and the M3 kit's missing pieces asked again, each with its three tries (his word: M4 begins with the
            // whole kit)
            java.util.Map.entry("m34_kit_again", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's flooded start, look 92) the leave from a spot a mine gave up ends
            // only on dry ground 48 from every fresh spot given up, its goal moved on along the way while it does not, the next way
            // past 120; the land walked to from open water is one 48 from every such spot when one lies within 64; the place watch
            // and its fires are kept over a task made anew, BranchMineTask, MineLeave, LandFinder
            java.util.Map.entry("mine_leave_dry", 1.0),
            // (31 Dec 2026, a fault fix) on the water at the end of such a stretch, the leave goes to the nearest dry land in view that is
            // 48 from every spot given up before it goes on along the way (BranchMineTask.leaveToLand)
            java.util.Map.entry("mine_leave_land", 1.0),
            // (fixes of 14 Nov 2026, a live look at the test heel's night start with an empty bag on bare stone, a stony shore rim:
            // no ground the hand digs, no hole, three tries elsewhere at the same feet and then a wait in the open till morning; a
            // second night on a snowy slope, a wall cell over a drop that would not shut, the hand dig elsewhere 2 min 20 s after
            // the third try; the buddy's ObtainSafe and DigIn)
            // with fewer than 5 blocks in the bag and no hole to dig: logs within 24 punched by hand, up to 3, made into planks in
            // the 2x2 grid when no monster is about, then the shelter again where the buddy stands; at blocks first when the ground
            // the hand breaks gave too few, and in place of the open wait once no try elsewhere and no dig-in by hand is left
            java.util.Map.entry("shelter_logs_first", 1.0),
            // with fewer than 5 blocks in the bag and no site to dig within 16, no tries elsewhere: they kept the same feet
            java.util.Map.entry("shelter_skip_tries", 1.0),
            // the tries elsewhere spent and no cell to dig in by hand: with blocks enough for the walls and the top, a walk to the
            // nearest open cell within 24 whose four walls stand on ground, and a shut-in on the spot there
            java.util.Map.entry("shelter_flat_walk", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's night start on frozen-ocean ice: an empty bag, no ground the hand
            // breaks, the nearest log about 70 blocks off, "cannot shut, blocks 0" every 30 s for 6 minutes in the open, a creeper,
            // and after its run of 24 blocks no new search) with no way to shelter left (too few blocks, the tries spent, no walk by
            // hand or to flat ground, logs first used up or none in reach) the night's hole of the whole order gives up for now and
            // the order's step runs; a new hole looks again once the bag holds 5 or more blocks or logs, or 16 or more blocks from
            // where it last searched, 30 s after at the soonest (the buddy's ObtainSafe, Obtain, DigIn)
            java.util.Map.entry("shelter_none_go_on", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's flint loop: a gravel column at a pond's edge, the flint rolled
            // into the water, each detour out of time, its blocks banned one by one, and the gravel that fell in from above
            // started the next detour at the same place for 3 to 5 minutes, 159 ban lines) a detour for a falling kind (gravel,
            // sand) that ends out of time, led too far, or capped with nothing got bans the columns of its box as one area for the
            // ban's time; gravel or sand with water beside it or beside the cell under it is not started on, TakeAlongChain,
            // FallBans
            java.util.Map.entry("take_along_falling_ban", 1.0),
            // (fixes of 14 Nov 2026, a live look at the test heel's gold mine at y -17: the ore's worn iron pickaxe and the rock's
            // worn stone one took turns in hotbar slot 5, about four swaps a second for 18 minutes, each a pause of the pathing, so
            // no path search ran; gold_rock_iron, which would have given the rock the iron one too, never ran: its once-a-second
            // clock began at Long.MIN_VALUE and the overflow said "looked a moment ago" for ever, a bug fixed with no key, Recent)
            // a hotbar slot a swap of HotbarTools filled is not emptied for another tool for 5 s, and the same pair of slots
            // swapped three times within a minute is refused for a minute, HotbarTools, SwapGuard
            java.util.Map.entry("hotbar_swap_guard", 1.0),
            // a run of the inventory pauser's pauses holds the pathing about 2 s at most, then 3 s with no pause, PauseCap
            java.util.Map.entry("inv_pause_cap", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's tunnel flip: a tunnel of its own at y 16 met water two cells ahead,
            // turned half round into the tunnel just dug, and from there the only closed way was back: 1042 half turns between two
            // cells in 322 s, each step reached at once, so no watch fired but the place watch, whose remedy was the same tunnel)
            // a step that turns half round against water keeps the step it refused for a game minute, and a way whose step comes
            // within a block of it is taken only when every way is like that; the tunnel's step back into the cell just left, the
            // step before back too (A to B to A), is a fire of the place watch, so the second gives the depth up; the place watch
            // fired in the tunnel of its own (mine_own_pit) gives the depth up; every turn of the step is logged, BranchMineTask,
            // TunnelFlip
            java.util.Map.entry("tunnel_flip_guard", 1.0),
            // (a fix of 14 Nov 2026, a live look at the test heel's flooded start, look 97: the leave from the flooded cave walked 120
            // blocks with no dry ground and ended on a ledge at the sea's height, dry for one tick of onGround; then at sea by a
            // one-block islet, the land picked, the walk to it and the staircase's step back into the sea took turns every tick for
            // 11 minutes, and the walk-outs counted only under a roof) the walk to land from open water is held until the buddy
            // stands on dry ground: a cell to stand in with no fluid in its four neighbours or in those of the block under it; no
            // staircase starts until 10 s after the last tick in open water, and the tunnel's hold on water (ice_start_tunnel_hold)
            // counts those 10 s as water; only such dry ground is land for that walk (looked for out to 96 blocks, as off the ice)
            // and ends the leave from a spot given up; a walk-out of open water counts with those under a roof (mine_water_streak),
            // BranchMineTask, LandFinder
            java.util.Map.entry("open_water_land_hold", 1.0),
            // (fixes of 14 Nov 2026, a read of 8 of test heel's 14 witch deaths since 13 Nov, 11 at the gold mine: the poison first,
            // then harming every 3 s within 10 with a line, 15 to 30 s to death; the run from the witch measured from the buddy's
            // own spot ended clear at 12 with the witch following, no bite while it had a line, no swing at 1 m with the run stuck)
            // a witch's hit, or a poison tick with a witch within 16, is the skeleton cover in place of the run: two down with the
            // top shut, the pillbox from the bag where the ground will not dig, the meal inside, out once the poison is over, the hp
            // is back to the cover's rule and no witch has had a line for 5 s; in water no cover (WitchRules, SkelCover,
            // SkelCoverTask, CombatCommit, CombatBrain)
            java.util.Map.entry("witch_cover", 1.0),
            // a witch within reach is a melee foe with a sword or an axe at hand and no other shooter with a line within 16, and in
            // any hand once the run is cornered or the cover is hit through (CombatCommit, CombatBrain)
            java.util.Map.entry("witch_melee_reach", 1.0),
            // poisoned, a witch 5 or more off or with no line keeps no bite shut, and a golden apple goes down under 10 hp
            // (CombatBrain, FoodChain)
            java.util.Map.entry("poison_eat", 1.0),
            // (fixes of 14 Nov 2026, a read of early deaths in the test heel, whole runs from an empty bag at 1x) a melee mob on a
            // mount (a zombie on a zombie horse with a spear, a chicken jockey) is never run from on foot: a mount outruns the
            // buddy, and a night start's run of 93 blocks uphill took four spear hits from 3 blocks off ('speared by Zombie' 15
            // times in the records since 13 Nov); with a sword or an axe at 14 hp or more it is fought, else the dug-in cover
            // takes the buddy where it holds (two down with the top shut, or a shut pillbox), held while a mounted mob is within
            // 16 and 5 s after; a run under way ends there, and a fight's bail goes into the cover; with no cover to be had the
            // run as before (MountRules, CombatCommit, CombatBrain, SkelCover)
            java.util.Map.entry("mounted_no_run", 1.0),
            // (24 Dec 2026, fault fixes) that cover at any hp, a box of blocks first, else a hole, in sand too; no pillar against a rider that reaches up it (MountRules)
            java.util.Map.entry("mount_hole", 1.0),
            java.util.Map.entry("mount_no_perch", 1.0),
            // the skeleton cover's pillbox on flat bare ground gets its top: the top cell over the head has no face to go against
            // there (1 of 5 cells shut and no top, then a knock off the spot, the run and 7 arrows), so a block goes on a wall
            // cell's top first, clicked at the top of a jump (the wall's top face is in sight only with the eye over it), and the
            // top against its side; before a side goes in the buddy steps to the middle of the cell, so the body no longer stands
            // in the cells toward the skeleton (SkelCover, SkelCoverTask)
            java.util.Map.entry("pillbox_top_support", 1.0),
            // inside a shut cover (the four cells at the eye's height and the one over the head solid) a melee mob at the walls
            // is no reason to leave it: no fight or run is started on it while the cover holds, and the aura swings at one that
            // hits in reach with a line, under the flee line too; a shut pillbox was left at once for a fight with a spider and
            // skeletons and a zombie killed the buddy outside it (SkelCover, CombatCommit, CombatBrain, MobDefenseChain)
            java.util.Map.entry("pillbox_hold_melee", 1.0),
            // (19 Dec 2026, a fault fix) shut in the cover a melee mob outside with no line keeps no meal shut: an enderman by the
            // walls stopped 24 of 25 bites in five minutes at 0.9 hp, and the witch found the buddy at 5 (realfort-mobs16 r22),
            // SkelCover.mealWalled
            java.util.Map.entry("shut_in_meal", 1.0),
            // (19 Dec 2026, a fault fix) boxed in by a creeper a raised shield is never let go for a block over the head or beside the
            // buddy, CreeperCap.mayCap
            java.util.Map.entry("cap_keeps_shield", 1.0),
            // (fixes of 14 Nov 2026, a look at the test heel's table and fuel loop: the furnace for the chestplate's 8 ingots put the
            // crafting table down, the table out of the bag held one more log back from the fuel, 9.0 smelts became 7.5, the smelt
            // left the furnace craft for a fuel trip, the cut table went back in the bag before the trip reached its log 9 blocks
            // off, 9.0 again, the furnace craft again, the table down again: 25 minutes in the open, three hits, the night's shelter
            // held back) a crafting table standing within the bench's reach (the craft's own, put down or going down, or any within
            // WalkCost.STATION_NEAR) counts as one in the bag for the wood the furnace keeps, so putting it down never changes the
            // fuel count, WoodFuel, CraftInTableTask
            java.util.Map.entry("fuel_table_standing", 1.0),
            // a cut craft's table is not taken back while the task that ticked the craft still runs (not the run's wrapper) and
            // the craft's item is not in the bag, three game minutes from the cut at most, StationsBack
            java.util.Map.entry("cut_parent_hold", 1.0),
            // at most two take-backs of a cut craft's table at one spot (4 blocks across) in a game minute; past that the table
            // is left standing, with a line, StationsBack
            java.util.Map.entry("stations_back_cap", 1.0),
            // (fixes of 14 Nov 2026, look 98, test heel's worn pickaxes: the gold mine ran two and a half hours and ended short at
            // 75 of 96 ingots; the kit's diamond pickaxe dug the rock in every gap with no stone one in the bag, 1561 uses to 0,
            // the batch of stone pickaxes spent the last planks, and from then on there was no pickaxe at all for half an hour)
            // the kit's diamond pickaxe stays off a block a stone pickaxe takes while another pickaxe digs it, and with none the
            // mine makes a stone one first, the keep's sticks too; with nothing to make one from, a line, and the diamond one
            // digs (ToolPick, HotbarTools, BranchMineTask)
            java.util.Map.entry("kit_diamond_off_rock", 1.0),
            // the mine's batch of stone pickaxes for the rock counts only the sticks and planks past StickReserve's keep
            // (BranchMineTask.cheapPick)
            java.util.Map.entry("cheap_pick_keep", 1.0),
            // the next pickaxe: a diamond one from three diamonds when no iron or stone one can be made, and up to the surface for
            // three logs when the wood is what the bag lacks, the log climb of log_far_surface (StickReserve, BranchMineTask)
            java.util.Map.entry("next_pick_more", 1.0),
            // a branch mine for an ore stone cannot take (gold, the slime dig's, diamonds) neither starts nor goes on with no
            // pickaxe above wood in the bag: the next pickaxe first, from the bag, by the trip up for logs, else the catalogue's
            // stone pickaxe (BranchMineTask)
            java.util.Map.entry("slime_dig_needs_pick", 1.0),
            // (a fix of 13 Nov 2026, test heel's first stone under the rigs' anti-xray, where every buried block below y 64 reaches
            // the client as an ore: with legitMine on in the overworld and the best stone more than 8 blocks below the feet, or
            // none known, a pit four deep at the feet first, so the real stone shows and the look round the feet takes it,
            // MineAndCollectTask)
            java.util.Map.entry("stone_pit_first", 1.0),
            // (a fix of 14 Nov 2026, test heel's first stone: the pit's searches through the fake ores found no path, "no stone in
            // 30 s" with no block dug, twice, then 8 minutes of no-path bans) the pit is dug by breaking the block under the feet
            // one at a time, standing on it, the world read again after each break; a pit that dug nothing does not count
            // against the two a task, and the pit's column is refused where Baritone would refuse a block of it (water beside,
            // MineAndCollectTask, StoneDigRank)
            java.util.Map.entry("stone_pit_direct", 1.0),
            // (fixes of 14 Nov 2026, a read of 22 test heel runs that reached the gold and lost it) the gold mine and the slime dig go
            // down from the surface with two pickaxes above wood besides the kit's diamond one and the wood for one more, fetched up
            // there (BranchMineTask, StickReserve.surfaceReady): three runs stalled 35 to 45 minutes in a cave, the logs on the
            // surface out of reach
            java.util.Map.entry("mine_kit_surface", 1.0),
            // with no pickaxe above wood, the log climb walks back up the way the buddy came down (DownTrail, TrailBackTask) before
            // the climb by hand, and the next pickaxe is made at a crafting table standing within the bench's reach when the table
            // is what the wood lacks (MineAndCollectTask, BranchMineTask): no pickaxe at y 10 to 26 in a dripstone cave, every
            // climb by hand "no way up"
            java.util.Map.entry("pickless_way_out", 1.0),
            // (fixes of 14 Nov 2026, two test heel runs) under the overworld's anti-xray the tunnel's column scan ends at a buried
            // cell that is no stone and no plain ground (it may be a fake), a band under the stone the pick had is not latched, and
            // a band whose picks end no path three in a row is let go, so the pit may start (MineAndCollectTask, StoneDigRank): a
            // band latched on a cave's ceiling 16 under the feet, past the fake ores, took 45 minutes and 777 no-path bans with no
            // cobblestone and no pit
            java.util.Map.entry("tunnel_no_fakes", 1.0),
            // with no pickaxe above wood the food climb walks back up the way the buddy came down first (DownTrail, TrailBackTask;
            // it needs pickless_way_out, which keeps the trail), the staircase by hand only from where that walk ends short
            // (SurfaceFoodTask): with no pickaxe at y 13 to 46 in a cave, 360 "No path found" in 32 minutes climbing by hand
            java.util.Map.entry("food_climb_trail", 1.0),
            // a mob that strikes out again on "couldn't reach": 60 s, 120 s, 240 s, then for the run or until it hits us (Bans,
            // BanPolicy): one zombie banned 25 times in 40 minutes, 60 s each time
            java.util.Map.entry("entity_ban_grow", 1.0),
            // a foe behind a block that is not dug for the water by it is let go of after ten seconds in reach (WetWall): 20 minutes
            // up and down a tunnel after three skeletons in an underground lake (mobs38 run 40, 25 Dec 2026)
            java.util.Map.entry("wet_wall_ban", 1.0),
            // a melee foe that never comes to the buddy's stand on an edge over lava is let go of after thirty seconds (EdgeWait): 16
            // minutes on one cell for a magma cube (afschudden.B run 55, 26 Dec 2026)
            java.util.Map.entry("edge_wait_ban", 1.0),
            // a spot a branch mine left, or gave up leaving, is not left again by a later mine of the order (MineLeave, BranchMineTask):
            // the route's switch between the helmet and the gold made a new task that set out from the same spot again
            java.util.Map.entry("mine_leave_once", 1.0),
            // the poke holes take the wanted ores they showed, in reach, with no hostile mob near (ShownOres, PokeMineTask): before
            // the golden helmet 3 of 18 shown ores were mined
            java.util.Map.entry("poke_take_shown", 1.0),
            // (the buddy's route, Alto.Run, ObtainRoute.goldClock) the gold piece of M3.3 runs on past its 40 minutes while the gold
            // in the bag rose within the last 20, all its tries together six game hours at most: 5 of the 22 runs gave the gold up
            // while it still rose, one at 90 of 101
            java.util.Map.entry("gold_runs_on", 1.0),
            // at night the skeleton cover's far exit (no skeleton within 20 for 5 s) waits for full hp (SkelCover.Hold, CombatBrain):
            // early deaths since heel-17 ran at 6 to 7 hp in the dark after the cover was left
            java.util.Map.entry("cover_night_hold", 1.0),
            // (fixes of 14 Nov 2026, the first run from a bare start that met the whole kit: 10 rods, dead on the way out) phase 7
            // goes out by the portal the buddy came in by first, and a frame passed over stays out of every pick, a live portal's
            // cells too (RouteRules.exitOwnFirst, EnterNetherPortalTask.standableCell): the exit picked a portal across the lava
            // sea twice in the tick it passed it over
            java.util.Map.entry("exit_own_portal", 1.0),
            // the exit's walk with no block it may place builds with the bag's cobblestone above the stand's keep (CollectBlazeRodsTask,
            // AltoClefSettings.capReserve): the buddy stood two minutes on a pillar in the lava sea with 37 cobblestone counted as
            // spoken for by the levels of user tasks finished long before
            java.util.Map.entry("exit_free_stone", 1.0),
            // a user task done with the crafting table its last craft put down still standing hands it to the next task's way back
            // (StationsBack.rootDone): a finished root is dropped without a stop, so the table stayed and was nobody's
            java.util.Map.entry("root_done_table", 1.0),
            // a table, furnace or smoker whose walk got "0.0 blocks" from where the buddy stands is banned at once
            // (DoStuffInContainerTask, PathingBehavior.noStepHere): two minutes of such searches before the fifth miss banned it
            java.util.Map.entry("station_no_step_ban", 1.0),
            // a branch mine made anew within 48 blocks of the tunnel of its own an earlier mine began at its height goes on with
            // that tunnel, and the band exits that lead to one count over mines made anew (OwnTunnel, BranchMineTask): a pickaxe
            // craft made the mine anew twice and each forgot its tunnel, 27 minutes of the iron leggings at 6 of 7 raw iron
            java.util.Map.entry("mine_own_keep", 1.0),
            // baritone's mine stopping for no path twice within ten game minutes and 100 blocks turns the branch mine to a tunnel
            // of its own, a quarter turned; a second such turn within 100 blocks in 30 game minutes gives the depth up
            // (OwnTunnel, BranchMineTask, MineProcess.noPathStops): it shuttled 88 blocks through an old tunnel, 43 such stops
            java.util.Map.entry("mine_no_path_tunnel", 1.0),
            // at 8 hp or less the skeleton cover's give-up (an arrow in the shut hole, arrows in the pillbox, no block of it in)
            // digs two down and shuts the top instead, once a cover (SkelCover.lowDig, SkelCoverTask): since heel-17 the cover
            // gave up in 4 of 23 runs and the buddy ran in the open at 6 to 7 hp and died
            java.util.Map.entry("cover_low_dig", 1.0),
            // (the buddy's route, Alto.Run, ObtainRoute.goldOver) a gold try stopped from outside banks its time on the game clock,
            // not the wall clock, and M3.4's gold runs on M3.3's clock and budget, not mined again once its six game hours are
            // spent or its last try ended with no rise: the six hours fired a median 52 minutes into M3.3, and M3.4 then asked
            // the gold as three plain 40-minute tries, 31 of the 65 runs lost in M3.4
            java.util.Map.entry("gold_clock_fix", 1.0),
            // the buddy's gold try (M3.3's or M3.4's gold piece) in a gold mine with no unworn pickaxe above wood left and none of
            // iron or diamond to make from the bag ends as "pickaxes worn", the kit's worn iron and diamond pickaxes kept
            // (BranchMineTask.picksWorn): a stone one was made and the kit's wore through on the ore, then M3.4 asked them again
            // under the ground with no wood, 6 stalls of heel-27/28
            java.util.Map.entry("gold_keep_picks", 1.0),
            // a frame cell that will not go in drops the portal's site after 3 clicks given up on it or 2 minutes of placing with no
            // frame block put in; a new site at least 8 blocks from every dropped one, which stays out for the run
            // (ConstructNetherPortalObsidianTask.siteGivenUp): the click banned its block, wandered and came back to the same cell
            // 47 to 84 times over 30 to 74 minutes, 7 stalls of heel-27/28
            java.util.Map.entry("frame_new_site", 1.0),
            // (off; an A/B's B arm turns it on, test nachtgat) the night hole when the bed fails: tonight's bed spent, or slept in
            // for nothing ("the night did not pass", "woken before the night passed"), or no bed at all calls the hole as a death
            // did (NightShelter.bedless, GamerTask.shelterTick), and a cover taken on the surface at night is held until dawn
            // (SkelCover.Hold.tillDawn): about 51 of 132 deaths before the iron tools in whole runs were on the surface at night
            // with no shelter, the bed slept 6 of 146 nights on one lane of the shared servers, and the hole was never dug
            java.util.Map.entry("night_hole_bedless", 0.0),
            // (off; an A/B's B arm turns the three on together, test vlucht, 17 Nov 2026) the overworld's flee: 126 of 476 whole runs
            // from a bare start died before the iron tools, about 110 of 340 overworld deaths during a run.
            // one_melee_fight: exactly one plain melee mob on the buddy, at most one skeleton with a line, no creeper within 8, a
            // sword or an axe in the bag, on the ground, hp at max(4, 2.5 x its worst hit) or more: its fight in place of the low hp
            // run, the fight's bail, the run's no-turn when hurt and the cap's new run (CombatCommit.meleeHold)
            java.util.Map.entry("one_melee_fight", 0.0),
            // cover_keep: the skeleton cover under way is not left for a low hp, shot or crowd run while the threat is arrows alone
            // (no melee mob within 4 or on the buddy, no creeper within 6): 30 of 98 deaths in a run ran straight out of an
            // unfinished or broken cover (CombatCommit.coverKept)
            java.util.Map.entry("cover_keep", 0.0),
            // flee_arrow_dig: a run under the cover's hp line that took a skeleton's arrow digs in where the ground digs, with the
            // threat arrows alone, the cover taken whatever its retry waits for, the arrow counted for 1 s (its knock lifts the
            // buddy off the ground the 5 ticks the old rule gave it): arrows killed about 45 of 98 that died in a run
            // (CombatCommit.arrowEndsRun, SkelCover.Hold.force)
            java.util.Map.entry("flee_arrow_dig", 0.0),
            // (off; an A/B's B arm turns the three on together, test staven, 17 Nov 2026) the route's phase 6, the other rods under
            // the brewed potions: whole runs passed it 39 of 62 times, the drill with the same fortresses 56 of 63.
            // fireproof_food_reserve (read by the buddy, Alto.wantsHome): with fire resistance on or a fire resistance potion in the
            // bag, an order of blaze rods in the nether goes home for food under 12 points, not 36; under 12 the hungry rule still
            // sends it. 10 of 59 whole runs went home for food in the middle of the rods (9 lost), the drill's 48 steaks never did
            java.util.Map.entry("fireproof_food_reserve", 0.0),
            // box_crowd_hold: the brew box stays shut under fire resistance while 3 or more blazes are within 4 of the buddy, at
            // most a minute (BoxCrowd): 5 of 23 phase-6 losses opened the box into a crowd and died to bites within 1.5 minutes
            java.util.Map.entry("box_crowd_hold", 0.0),
            // camp_step_in: three game minutes at the fire-proof camp of the pillbox's open side with no rod and no blaze gone
            // after, a stand within 4 of the spawner (CampStepIn): 2 of 23 losses waited there 15 minutes with no blaze in reach.
            // on since 20 Nov 2026 by the maintainer's word (steering 203): 3 of 6 phase-6 stalls read were the camp waiting with
            // 5 or 6 blazes hovering 6 to 9 off, never in reach
            java.util.Map.entry("camp_step_in", 1.0),
            // potion_step_in: under a short potion (3:00 or less in all, the traded one) the step-in comes after 30 s with no rod
            // and no hit on a blaze, while 60 s or more of the effect are left; with 25 s or less left and no potion in the bag the
            // buddy leaves the stand for the open side, only a biting blaze fought on the way (CampStepIn.due, CampStepIn.leaves).
            // in phase 4 the camp stood still about 55% of four potions' time, about 1 rod a potion, and every death read came
            // as the effect ended with 6 to 12 blazes about (25 Nov 2026)
            java.util.Map.entry("potion_step_in", 0.0),
            // (on since 19 Nov 2026: test obsidiaan confirmed the four together, alive with the ten obsidian A 66, B 77 of 90 pairs,
            // z 2.12 against 2.00, deaths 24 against 12; before, off and turned on by its B arm) the route's M3.2, ten obsidian cast
            // with lava and a water bucket: of 369 whole runs that began it 66 were lost there, 61 of them dead.
            // cast_band_here: the obsidian task's lava fetch keeps to the band around the buddy's own height for its first minute,
            // not around max(y, 60) (LavaHunt.inBand, PlaceObsidianBucketTask.bandHere); deep down every pool near the cast was
            // out of the band and the fetch wandered, "25 known, 0 passed" 528 times in 150 game logs. the bucket portal keeps its band
            java.util.Map.entry("cast_band_here", 1.0),
            // deep_food_late (read by the buddy, Alto.wantsFood): in M3.2 the deep stretch's daytime floor for a food trip to the
            // surface is 16 points, not 40; hungry now and under 12 still send it. 17 of 28 logged losses had a trip in M3.2, of
            // 10 to 17 game minutes, nearly always into the night, and the cast was built again where the trip ended
            java.util.Map.entry("deep_food_late", 1.0),
            // dig_lava_check: in the overworld no block is broken that has lava beside, over or under it, or an open cell beside
            // it with lava beside or over that cell (LavaBreak, a break avoider of AltoClef's; GetDownColumnTask holds its dig):
            // the path broke the block beside a pool just scooped, and a dug-in cover dug down into lava
            java.util.Map.entry("dig_lava_check", 1.0),
            // spare_shield_deep (read by the buddy, Alto.spareShield): on the route's deep stretch the spare shield is made only
            // from the bag's makings, as outside the overworld: no climb to the surface for wood
            java.util.Map.entry("spare_shield_deep", 1.0),
            // (fixes of 16 Nov 2026, a frozen-ocean start: 31 minutes of loops in M3.3's gold, no gold) the open water's land
            // search rules ice out as the ice rule's does and both ask the same search, the sea ice no dry ground for the walk out
            // of the water (BranchMineTask, ice_same_land); the ice rule picks its land again only in the land's column or after
            // half a minute, not one step short (ice_pick_at_column); an iceberg's top is no land, its column looked down to the
            // sea's top block for ice (LandFinder.icyColumn, ice_berg_not_land)
            java.util.Map.entry("ice_same_land", 1.0),
            java.util.Map.entry("ice_pick_at_column", 1.0),
            java.util.Map.entry("ice_berg_not_land", 1.0),
            // the walk off the ice is not dropped on one cell with no ice under it, and it goes to no land in the base's box
            // (BranchMineTask): from a base in a frozen ocean it took turns with the staircase and with the walk off the box, five
            // game minutes in one run (realfort-trapbasis2-proef run 2, 25 Dec 2026)
            java.util.Map.entry("ice_walk_hold", 1.0),
            // (26 Dec 2026) baritone's way down is not cut short by the walk off the base's box, and the base's own floor over the sea
            // is no land: twelve minutes on that floor over a frozen ocean (realfort-ijszee-proef run 3), BranchMineTask
            java.util.Map.entry("off_base_down_first", 1.0),
            java.util.Map.entry("land_base_solid", 1.0),
            // (a fix of 16 Nov 2026, box 1 lane t1: the brew's pillbox planned for 15 blocks with 9 in the bag starved, 15 s a wall
            // block, till the potion ran out and the blazes killed the buddy) the brew's box by the spawner is refused when it needs
            // more blocks than the bag holds, the box of its own then (CollectBlazeRodsTask.routeBrewBox); and a pillbox with no
            // block in the bag a click may place gives up at once (BlazePillboxTask)
            java.util.Map.entry("brew_box_bag_check", 1.0),
            // (a fix of 16 Nov 2026, the same run: 113 netherrack thrown in the piglin trade, 25 basalt after it) in the nether
            // netherrack, blackstone and basalt are the building blocks to keep, 96 of them, netherrack first: never junk there,
            // and the barter's junk (nether brick, soul sand, gravel) goes first (GarbageRules.netherKept, junkNether; the buddy's
            // own junk rule, ObtainSafe.junkSlot, the same)
            java.util.Map.entry("nether_keep_rack", 1.0),
            // (a fix of 16 Nov 2026, box 3 lane t4: the brew errand flipped at the wart reach's edge, each pick restarting its
            // give-up, one wart held 10 minutes) the wart held stays in reach to the reach + 16, and the same wart picked again
            // keeps its clocks (RouteRules.wartHeldInReach, CollectBlazeRodsTask.wartFetch)
            java.util.Map.entry("wart_hold_reach", 1.0),
            // (a fix of 16 Nov 2026, cascade t1: a tunnel of its own shuttled 3 minutes between two waters 13 cells apart, one
            // half turn each 2.7 s, which the A to B to A check never sees) a half turn against water facing back at another cell
            // within a game minute of the last is a fire of the place watch; in the tunnel of its own the depth is given up
            // (TunnelFlip.refuse, BranchMineTask)
            java.util.Map.entry("tunnel_shuttle_guard", 1.0),
            // (off; an A/B's B arm turns it on, test grotdek) the cover in a cave: where the floor will not dig, a cell 1 wide and 2
            // high dug into the nearest cave wall within 3, stepped into and its opening shut with a block at the head's height
            // (the feet's too when needed), instead of the pillbox; a notch on offer counts as ground that digs for the cover in
            // place of a run (CaveNotch, SkelCoverTask, CombatBrain.notchHere): 38 of 132 deaths before the iron tools were
            // underground in M2.1, the pillbox "no ground to dig here" in 6 of 11 read, a low-hp run kept and cornered in 8 of 11
            java.util.Map.entry("cave_notch_cover", 0.0),
            // (his word, steering 182, 13 Nov 2026: the trade goes on to a second fire resistance potion before the fortress)
            java.util.Map.entry("route_trade_potions", 2.0),
            // (off; E1128-2105.1, asked of him 28 Nov 21:50) with those potions and no slime ball or magma cream in the bag, the
            // rest of the gold to the piglins at hand, the first search or wait ending it; a cream drop is then a core drop for
            // the bag's room (RouteRules.tradeRest, FireResTrade, StorageHelper)
            java.util.Map.entry("route_trade_rest_noball", 0.0),
            // (steering 212, 28 Nov 2026: orders from a stocked base) seconds of fire resistance in the bag at the order's start that
            // skip the trade, the wart, the cream and the brew (RouteRules.baseFireDone, CollectBlazeRodsTask.tradeFireDone)
            java.util.Map.entry("route_base_fire", 900.0),
            // (steering 212, 28 Nov 2026) an order that carries its base looks into every chest of the base and takes the loadout
            // of its deepest leg before the planner starts (PackFromBaseTask, BasePack); an order without a base never does
            java.util.Map.entry("base_pack", 1.0),
            // (steering 212, 29 Nov 2026: all preparation at home) an order from a stocked base whose way goes into
            // the nether, with no fire resistance in the bag after the pass, takes the brew's makings from the base and brews one
            // round at the base's stand before it sets out (HomeBrew, BrewAtHomeTask); a brew that fails leaves the route's own
            java.util.Map.entry("base_brew_home", 1.0),
            // (a fix of 11 Dec 2026, the maintainer's rule: all preparation at home) a turn home for gold in the middle of an order
            // brews at the base's stand too when the bag holds less than one round of fire resistance (HomeBrew.topUpFireRes). the
            // gold turn took the gold, the food and the kit but brewed nothing, and the route then brewed walled in by the portal
            // in the nether, six minutes with a full bag (realfort-t2b r19)
            java.util.Map.entry("brew_home_topup", 1.0),
            // (the maintainer's rule, 29 Nov 2026: all preparation at home) the brew at home with no magma cream in the base but a
            // slime ball: the pass takes the ball and a second blaze powder, and the cream is crafted at the base when the stand
            // asks for it (HomeBrew.creams, BrewFireResistanceTask); with fire resistance enough for route_base_fire in the bag,
            // the route then asks no slime ball. why: orders of magma cream died 4 of 4 and 5 of 8, into the basalt deltas with
            // no fire resistance, the base holding no cream (the rig keeps the ordered item out) and so nothing brewed
            java.util.Map.entry("base_cream_home", 1.0),
            // (the maintainer's rule, a fix of 30 Nov 2026: an order at a stocked base takes what the base holds, or makes it there
            // from its stock, before it goes out) an order of magma cream in the overworld takes the slime balls and blaze powder
            // the known containers hold (the base's chests the stocking pass opened), as many as its creams want, and crafts the
            // creams in the bag's own grid before any hunt; never a fetch of either, and what the bag and the containers lack
            // leaves the nether's hunt as before (CreamHome, CollectMagmaCreamTask.atHome). why: the cream went straight to the
            // nether, and 13 of 27 cream orders died there, though a player's base often holds the makings by the stack
            java.util.Map.entry("cream_order_home", 1.0),
            // (his rule, 29 Nov 2026, the base plan's store step) an order from a stocked base, back by the bed with its count
            // and nobody to hand it to, puts the goods into the base's chests, the nearest to the bed with room first, before
            // it is done (BaseStore, StoreAtBaseTask); off, the goods stay in the bag as before
            java.util.Map.entry("base_store_home", 1.0),
            // (29 Nov 2026, a fix, row E1129-0905.1) the sword's chase of creepers for their gunpowder keeps the bow hunt's tally
            // and gives the order up alive as the bow hunt does (2 blasts that hurt, or 10 game minutes of the hunt without a
            // gunpowder): CreeperStep's step at 4 never lets the sword's 3 land, and a tnt order chased 137 creepers for 40
            // minutes with none killed (CreeperBowHunt.tallied, KillAndLootTask)
            java.util.Map.entry("creeper_hunt_giveup", 1.0),
            // (7 Dec 2026, a fix, row E1207-0905.3; read by the buddy, Alto.slimeHuntGaveUp) a slime ball order gives up alive after
            // 20 game minutes of the slime hunt with no slime in reach and no ball gained: the hunt had no end of its own, and 13 of
            // 14 slime ball orders from a base mined till the rig stopped them at 40 minutes (SlimeHunt, KillAndLootTask)
            java.util.Map.entry(SlimeHunt.SWITCH, 1.0),
            // (16 Dec 2026, a fix, row E1212-1505.3; read by the buddy, Alto.mobSearchGaveUp) an order gives up alive after
            // mob_search_minutes (45) of the search for a wild animal's drop (leather, wool, feathers, an ink sac) with none of the
            // kind in sight: the search was a bare wander with no end, and a leather and two wool orders round cold bases walked
            // 27-40 minutes with no cow or sheep till the rig stopped them (MobSearch, KillAndLootTask)
            java.util.Map.entry(MobSearch.SWITCH, 1.0),
            java.util.Map.entry(WalkCost.KEEP_SWITCH, 1.0),
            java.util.Map.entry(WalkCost.START_SWITCH, 1.0),
            java.util.Map.entry("sweep_shelter_gaps", 1.0),
            // (16 Dec 2026, a fix, steering 243 (1)) the calm slot of a dig with no better tool than the hand is never food: bread
            // there and the shield's raise swapped hand and sword every second, each swap starting the break over (MineStick.calmSlot,
            // ToolSet.getBestSlot)
            java.util.Map.entry(MineStick.CALM_NO_FOOD, 1.0),
            // (16 Dec 2026, a fix, steering 243.3; read by the buddy, Alto.pack) the pack takes the order's own tool from the base: an
            // axe for logs, a shovel for sand or soul sand (ObtainKit.orderTool): the kit had neither, and a real client's base sent
            // 8 oak logs out to be chopped by hand
            java.util.Map.entry("pack_order_tool", 1.0),
            // (17 Dec 2026, a switched count) how many blocks a nether order packs at the base, on its "more blocks" line
            // (ObtainKit.withBlocks). At the two fortresses across a lava sea (a2, b4) a third of the runs had under 8 of the 64
            // left at game minute 6, short of the spawner, and BridgeBudget prices a placed block twice under 64 to spare, eight
            // times under 16. Cobblestone from the base rather than netherrack dug there: no time under way, and no ghast's ball
            // breaks it. 128 in the test. 64: the pack as it was
            java.util.Map.entry("pack_nether_blocks", 64.0),
            // (16 Dec 2026, a fault fix, steering 243.1) a dig's damage ticks wait while they would run more than 75 ms ahead of the
            // wall clock since its start (DigPace, BlockBreakHelper): ticks in bursts after a slow frame finished digs 100 to 200
            // ms early, Vulcan's Fast Break A (21 flags since 10 Dec), and the delayed breaks behind Step C
            java.util.Map.entry(DigPace.SWITCH, 1.0),
            // (16 Dec 2026, steering 243.1) Baritone's own look turns at most 60 degrees a tick (TurnCap, LookBehavior.capped): a
            // bridge's place came the tick after a turn of 156-180 degrees, Vulcan's Scaffold I. Smoke realfort-hand2 16 of 16 home
            // (17 Dec 2026: a look that clicks only; a capped walk's look held W the wrong way, two falls off a bridge's end)
            java.util.Map.entry(TurnCap.SWITCH, 60.0),
            // (19 Dec 2026, a fix) and on the ground the walk keys wait for such a look, two ticks at most (TurnCap.holdsWalk): a dig on the
            // walk pushed the body off its own bridge while the head was still turning
            java.util.Map.entry(TurnCap.WALK_HOLD, 1.0),
            java.util.Map.entry(TurnCap.SHORT_WAY, 1.0),
            // (19 Dec 2026, a fix) a bridge whose next block lies in the bag swaps it into the hand standing on its last block, not
            // hanging over the drop, where no swap goes out (MovementTraverse.waitForSwap)
            java.util.Map.entry("bridge_swap_first", 1.0),
            // (20 Dec 2026, a fix) and a bridge whose hands bite or drink stands still until they are free, its path kept
            java.util.Map.entry("bridge_hands_wait", 1.0),
            // (19 Dec 2026, a fix) sandstone and terracotta that lie buried are ground in the base's grounds (BaseGuard.layer): a way
            // up out of a mine by a desert or river base ended under them
            java.util.Map.entry("grounds_buried_layers", 1.0),
            // (16 Dec 2026, a fault fix) a lie-down that did not pass the night spends tonight's bed (NightSleepTask.fail,
            // NightSleep.Budget.napped): lying down already reset the phantom count, and on a server that keeps its night for one
            // sleeper (Tweakcraft, the rig's practice2) each next try ends the same: realfort-dutje3-proef r2 put the bed down,
            // lay 31 s and took it up three times a night
            java.util.Map.entry("nap_once", 1.0),
            // (17 Dec 2026, a fault fix; critic-log 17 Dec 01:05) the ghast shelter's way back to the last ground stood on only within
            // max(6, half the way sideways) up or down (GhastCover.rise): realfort-t2f r125 dug its own pillar down 55 blocks in a
            // ghast's sight to a ground 27 sideways, and built it up again
            java.util.Map.entry("ghast_ground_rise", 1.0),
            // (17 Dec 2026, a fault fix) witch_melee_reach's fight never starts out of a shut cover (WitchRules.reachWaits, CombatCommit):
            // realfort-trekzo3 r17 left a hole shut on every side for a witch 4.5 blocks off and died to its harming in the open
            java.util.Map.entry(WitchRules.REACH_SHUT, 1.0),
            // (23 Dec 2026, a fault fix) nor out of a pillbox whose walls stand and whose top is still to come
            java.util.Map.entry(WitchRules.REACH_BUILDING, 1.0),
            // (17 Dec 2026, a fault fix; critic 17 Dec 03:40 'change': fill, not dig) a witch's shut hole with a side open at the
            // eye's height is walled at once (SkelCoverTask, witch_side_wall's box), not after the settle and the witch's line:
            // realfort-trekzo3 r17's wall began 3 s late, the witch stood in the open cell by then and threw through it
            java.util.Map.entry("witch_side_now", 1.0),
            // (17 Dec 2026, a fault fix, steering 243.1) the waiting packets are handled before every tick, not once a frame
            // (PacketsEachTick): at ten frames a second two ticks ran in a row, and a knock that came just after the frame's
            // packets missed both, Vulcan's Velocity A (95 flags since 10 Dec)
            java.util.Map.entry(PacketsEachTick.SWITCH, 1.0),
            // (17 Dec 2026, its other half) the second tick of a frame waits until it is due, 45 ms after the first: run right
            // behind it, it missed every knock that came later than the first tick took (a third of them)
            java.util.Map.entry(PacketsEachTick.APART, 1.0),
            // (29 Nov 2026, a fix) camp_stall's clock counts the chases between the walk's own ticks, a rod starting it again
            // (CampStallRules.clockTicks): blazes out of reach above held a run 15 minutes at one spawner
            java.util.Map.entry("camp_stall_gaps", 1.0),
            // (27 Dec 2026, a fix) the ghast shelter's waits do not count, two minutes at most (CampStallRules.shelterOff)
            java.util.Map.entry("camp_stall_shelter", 1.0),
            // (30 Nov 2026, a fix) a camp reached and then left more than 16 blocks behind starts its walk's best again, and a
            // chase that far runs the same give-up (CampStallRules.leftAgain): 15 minutes at rod 5 below the camp, look 244
            java.util.Map.entry("camp_left", 1.0),
            // (10 Dec 2026, a fix) camp_stall's clock stays at nought for 90 s after a rod or a blaze killed within 24 blocks of the
            // spawner, then runs (CampStallRules.rodsClock): a chase taking the spawner's blazes had it dropped 90 s after its
            // last rod, and the fortress sweep led away for 20 minutes at 6 rods, twice in a day
            java.util.Map.entry("camp_stall_rods", 1.0),
            // (11 Dec 2026, a fix) a spawner dropped for the run is taken back when a rod is picked up or a blaze killed within
            // 24 blocks of it (CampStallRules.takeBack): rods 1-7 came at a dropped spawner while the sweep walked away, a stall
            java.util.Map.entry("camp_takeback", 1.0),
            // (17 Dec 2026, a fix) and one dropped with under 48 blocks in the bag once it holds 96 (CampStallRules.takeBackBag): the
            // bridge ate the bag just short of the fortress, and the sweep walked away from it with 150 to 336 new blocks
            java.util.Map.entry("camp_takeback_bag", 1.0),
            // (19 Dec 2026, a fix) and one dropped with a full bag once the buddy is near it from a side the dropped walk never stood
            // on (CampSide): the refill kept the bag full, so the line above never took one back
            java.util.Map.entry("camp_takeback_side", 1.0),
            // (on since 21 Dec 2026: realfort-brug2 confirmed the three together at 89 pairs, home within 25 game minutes A 46,
            // B 69, stalls A 13, B 3, the guard clear)
            // (17 Dec 2026) the walk to a blaze camp goes back over its own bridge and digs blocks before the bag
            // is empty over the lava sea (CampRefill, CampRefillStep)
            java.util.Map.entry("camp_refill", 1.0),
            // (18 Dec 2026, with camp_refill; on since 21 Dec 2026, brug2) before the camp walk's bridge leaves firm ground: the
            // blocks its path will place, and some spare, against the bag; short, the difference is dug there first (CampRefill.gate)
            java.util.Map.entry("camp_bank_gate", 1.0),
            // (30 Dec 2026, a fault fix, on) that check never sends the walk back over the sea to dig: the first ground with room on this
            // side of it (CampRefillStep.gate)
            java.util.Map.entry("camp_gate_across", 1.0),
            // (18 Dec 2026, a fix) the obsidian of a lit nether portal's frame is never broken by a path or a mine
            // (MovementHelper.portalFrame): a path to a stem under the base portal's nether side broke its frame
            java.util.Map.entry("portal_frame_keep", 1.0),
            // (on since 21 Dec 2026: realfort-dorp4 with village_line, 16 wheat from nine bases with no village within 600, confirmed at
            // 30 pairs, home 27 against 16, z 2.84 against 2.45, the guard clear) a wander for something only on the surface (SurfaceWant: flowers, cane, cactus,
            // pumpkin, melon, bamboo, berries, cocoa, the biome-bound trees) keeps to the surface: the explore's heuristic aims at
            // the surface over each node's column instead of y 64 (ExploreProcess.SurfaceGoal), and a wander 8 or more under the
            // surface with no sky in view climbs out first (SurfaceClimbTask), no new climb for 15 minutes after one given up.
            // realfort-nooit r14 (orange tulips) spent its last 13 minutes in dripstone caves, realfort-idnaam5-proef r2 (stripped
            // acacia) was in one when its flight came due. the wander's depth line is written with the switch off too
            java.util.Map.entry(SurfaceWant.SWITCH, 1.0),
            // (18 Dec 2026, off, under test) the four tulips are wanted in the flower forest, the tulip itself the flight's sign
            // (BiomeWant.TULIPS): the order gets the line and the flight there instead of walking the plains' noise patches
            java.util.Map.entry(BiomeWant.TULIP_SWITCH, 0.0),
            // (21 Dec 2026) an order that hunts sheep, cows, pigs, chickens or rabbits and sees none flies its line for one
            // (BiomeWant.ANIMALS), after five minutes already where the land seen holds none
            // (on since 22 Dec 2026: 36 pairs of leather, wool and rabbit orders, 35 home with it, 28 without, none dead)
            java.util.Map.entry(BiomeWant.ANIMAL_SWITCH, 1.0),
            // (on since 21 Dec 2026, with surface_wander: realfort-dorp4 confirmed at 30 pairs, home 27 against 16) an order for wheat or
            // hay, or what is made of wheat, that wandered the rings' time with
            // neither in view flies the order's line for a village's hay (BiomeWant.VILLAGE), and walks on after a line that saw none
            java.util.Map.entry(BiomeWant.VILLAGE_SWITCH, 1.0),
            // (19 Dec 2026, a fault fix) an iron golem that swings at something else beside the buddy is no foe: the flag of a
            // neutral mob within 3.5 counted as "after us", and a blow at a golem that fights a zombie turns it on the buddy
            // (7.5 to 21.5 a hit). it counts once it hit the buddy or was hit (NeutralMobs, EntityHelper.isAfterUs)
            java.util.Map.entry("golem_grudge", 1.0),
            // (17 Dec 2026, a fix) in the nether the logs in the bag are placed once no other block is left to place
            // (InventoryBehavior.movementThrowaways, ThrowawayPicks.logsLast): a bridge over the lava sea ended two cells short
            // of the fortress with 16 logs in the bag, and a buddy with no block left could not get up the two it had dropped
            // onto its own bridge, so there was no way back for new blocks either
            java.util.Map.entry("nether_logs_last", 1.0),
            // (13 Dec 2026, a fault fix) with no spawner held, after 4 no-path bans on blazes more than 3 above with no rod and no
            // blaze in a bite for 60 s, those above and past a bite are let go for up to 5 minutes and the sweep goes on
            // (BlazeAboveHold): the potions went on blazes above with no path at a3 and a5, nothing handed the wheel back
            java.util.Map.entry("blaze_above_hold", 1.0),
            // (20 Dec 2026, on since 23 Dec, a fault fix, CampWalkHold) on the way to a spawner's camp, under fire resistance, after 4 no-path bans on
            // blazes and 60 s with no rod and none in a bite, every blaze past a bite is let go till the camp is reached; with no step
            // closer in 90 s the spawner is dropped. also for a spawner held whose walk has not begun; there without the potion too,
            // by the drop alone: 4 bans and 120 s of chasing in vain
            java.util.Map.entry("camp_walk_hold", 1.0),
            // (13 Dec 2026, a fix) with no fire resistance, a corner a blaze past a bite sees now is no heal wait: cover out of
            // sight or the plain run instead (BlazeFight.cornerSeen); two anchor deaths burned in one such corner at a5
            java.util.Map.entry("corner_seen_skip", 1.0),
            // (13 Dec 2026) in the nether the bar is topped up to full while calm, with the run's bite lines clear (no wither
            // skeleton within 14, no blaze within 10, nobody shooting; CombatRules.netherTopup): a wither fight at a bar of 16
            // has no regeneration against the wither's ticks (t2c r130)
            java.util.Map.entry("nether_topup", 1.0),
            // (13 Dec 2026) a run's planned-ahead path whose first 12 cells pass within 3 of a chaser now is discarded and planned
            // again (RunKeepAhead.stale): t2c r130's run turned back through its wither skeletons on a path planned 7 s before
            java.util.Map.entry("run_next_fresh", 1.0),
            // (13 Dec 2026) the cube blow pauses a run only with lava or a rim near; a wither skeleton in reach goes before a small cube
            java.util.Map.entry("cube_blow_run_hazard", 1.0),
            // (13 Dec 2026, a fault fix) the third step out of a fire from the same cell in a minute (20 s till 23 Dec) stands still for 1.5 s at most and
            // punches the fire out: the way home walked back into one burning cell 279 times in ten minutes with all nine rods and
            // stalled (FireDanger.Loop, WorldSurvivalChain.fireStep)
            java.util.Map.entry("fire_loop_punch", 1.0),
            // (1 Jan 2027, a fault fix) that hold for a fire beside the body too: 65 step outs from a fire the path only brushed
            // (FireDanger.loopNearOn)
            java.util.Map.entry("fire_loop_near", 1.0),
            // (13 Dec 2026, a fault fix) a poison tick is no new hit by a witch: only a harmful effect gained or the poison
            // lengthened by a new throw blames the nearest witch (lifts its no-path ban, counts as its hit); a tick lifted the
            // ban and the path led out of a shut hole at 5 hp to the witch (FoeRules.witchBlame)
            java.util.Map.entry("poison_tick_no_hit", 1.0),
            // (13 Dec 2026, a fault fix) a fortress the sweep hands to the old search while that search heads for a chunk more
            // than 128 blocks from it starts the search afresh round the buddy: a searcher kept from a dropped spawner walked
            // the buddy away, and the take-back rule gave the new fortress up (ObtainSweep.reseedOldSearch)
            java.util.Map.entry("sweep_hand_reseed", 1.0),
            // (13 Dec 2026, a fault fix of restock_keep_column) the nether restock never digs a column under the body's box, nor a
            // block of our own below the feet's row (kept for five minutes): the exit's restock took its own pillar top 23 times
            // with the body hanging over the edge, then mined the pillar from a bridge 5 off (NetherRestock.underBody, ownSupport)
            java.util.Map.entry("restock_keep_own", 1.0),
            // (13 Dec 2026, a fault fix) no arrow shield while the cover's hole is dug: a raised shield breaks no block, and its stand
            // held a witch cover's dig at 0 blocks for 6 s under three harming splashes (SkelCover.coverKeepsShieldDown)
            java.util.Map.entry("cover_dig_no_shield", 1.0),
            // (13 Dec 2026, a fault fix of nether_bridge_stone) a block put in by hand (a rim guard's drop side, a cover's wall) in
            // the nether with lava or a deep drop under it takes the bridge's order too: stones and other blast-proof blocks first,
            // and a held netherrack is swapped for one. the rim guard put netherrack on a bridge tip's drop side with 10 blackstone
            // in the bag, a ghast's ball blew it from under the feet, a fall of 28 blocks (CornerWallTask.wallItems with a cell)
            java.util.Map.entry("wall_blast_proof", 1.0),
            // (13 Dec 2026, the critic's change of that evening) on a narrow stand over the sea in the nether a ghast's ball neither
            // pauses the path nor raises the shield (the punch stays): the blast pushes a still body off whatever the shield
            // blocked, as on realfort-t2d r44's pillar top (PerchBall, MobDefenseChain.onPerch)
            java.util.Map.entry("perch_ball_no_stand", 1.0),
            java.util.Map.entry("perch_ball_punch", 1.0),
            // (20 Dec 2026, two fault fixes) that stand is the block that carries the body, also with the body's middle over air
            // after a push; and only a zombified piglin within 8 in the ball's way back keeps the punch from a ball there, where no
            // shield goes up for it (PerchBall, MobDefenseChain.onPerch)
            java.util.Map.entry("perch_carry", 1.0),
            java.util.Map.entry("perch_zp_line", 1.0),
            // (20 Dec 2026, a fault fix) on such a stand a meal or a drink lets go for a ball that comes, and none begins: no shield
            // goes up there, whose call ends the bite elsewhere (PerchBall.keepsHandFree, MobDefenseChain.punchGhastBall)
            java.util.Map.entry("perch_ball_no_bite", 1.0),
            // (20 Dec 2026, a fault fix) on such a stand the head starts for a ball as early as its turn needs, 12 to 24 blocks out: from
            // 12 on a turn of 100 degrees ended after the punch was due (PerchBall.aimFrom, MobDefenseChain.punchGhastBall)
            java.util.Map.entry("perch_ball_turn", 1.0),
            // (13 Dec 2026, same) on such a stand with the path's goal within 3 sideways and 24 up, and that climb shorter than the
            // way down, the ghast shelter lets the climb go on: r44's shelter dug its own pillar down 16 under the portal
            // (PerchBall.climbShorter, GhastShelterChain.perchClimb)
            java.util.Map.entry("perch_climb_on", 1.0),
            java.util.Map.entry("shore_walk_again", 1.0),
            java.util.Map.entry("lava_hold_range", 1.0),
            // (30 Dec 2026, a fault fix) at a passage two high with water in it the walk sinks before it goes in, instead of holding jump
            // with the head against the roof (LowRoof.asked)
            java.util.Map.entry("low_roof_bob", 1.0),
            java.util.Map.entry(PerchRules.SETTLE_SWITCH, 1.0),
            // (13 Dec 2026, same) the edge brake holds whoever has the wheel and whether a path runs, while no move key of ours or
            // Baritone's is down: a fight's paused path kept it off and a cube's leftover push slid the body off a one-wide
            // bridge (realfort-t2d r81; EdgeBrake)
            java.util.Map.entry("edge_brake_idle_keys", 1.0),
            // (13 Dec 2026, a fault fix) the plain pearl order (KillEndermanTask) takes PearlHuntTask's lava spot: after 20 s of the
            // last minute by lava for a foe it walks 32 blocks off the spot once and skips endermen within 24 of it for 3 minutes;
            // a pearl order stood 13 minutes at a cave's lava pool while eleven endermen were banned in turn (schild-proef r6)
            java.util.Map.entry("pearl_order_lava_leave", 1.0),
            // (14 Dec 2026, a fault fix) a path search made while the hands were paused (a drink, a bite) breaks and places nothing:
            // an empty answer from it is no failure, no way and no given-up goal; a drink's search banned a blaze 12 above as
            // having no way (realfort-rand-proef r5)
            java.util.Map.entry("paused_search_no_miss", 1.0),
            // (14 Dec 2026, a fault fix) low on air with the head under water, the walk to air swims to its cell by hand once it
            // got no closer in half a second: no Baritone path starts from a submerged cell, every search ended with no step and
            // the buddy drowned two blocks from air (realfort-mobs11 r120), WorldSurvivalChain, SwimToAirTask
            java.util.Map.entry("drown_swim_straight", 1.0),
            // (19 Dec 2026, a fault fix) the head in water that hangs in a cave's ceiling over dry room: the jump is let go and the
            // buddy sinks to the air under it. the held jump drowned it there, dry air under its chin (realfort-mobs16 r33),
            // HangingWater
            java.util.Map.entry("drown_hanging_water", 1.0),
            // the swim to air goes to a low doorway's height instead of holding the jump against the roof beside it (LowDoor)
            java.util.Map.entry("drown_low_door", 1.0),
            // (1 Jan 2027, a fault fix) no air over an open column: the way through the water to air round a corner, before the dig of
            // the block overhead (AirWay, SwimWayTask)
            java.util.Map.entry("drown_air_way", 1.0),
            // (1 Jan 2027, on since its trial: 11 of 12 home against 9, the first block sooner in 10 of 12) a nether forest's search goes
            // one way out after three minutes of rings (ForestLine)
            java.util.Map.entry("forest_line", 1.0),
            // (on since 2 Jan 2027, its trial: 12 of 12 home against 7) ancient debris is dug for, a stair to y 15 and a tunnel there (DebrisLine)
            java.util.Map.entry("debris_tunnel", 1.0),
            // and the tunnel does not turn back along itself while another way is open (DebrisLine)
            java.util.Map.entry("debris_fresh_line", 1.0),
            // and debris mined beside lava is waited for on the spot, a second at most, till the drop comes to us (DebrisHold)
            java.util.Map.entry("debris_lava_hold", 1.0),
            // and a block goes into the lava under it, so the drop does not sink (DebrisHold)
            java.util.Map.entry("debris_lava_plug", 1.0),
            // and a drop that stays lying there gets one sneaking step to the cell square to it, where no lava is by (DebrisHold)
            java.util.Map.entry("debris_lava_step", 1.0),
            // a bite in a boat: the oars rest till it has begun, and the wait for it is a second (BiteRules.oarsRest)
            java.util.Map.entry("boat_bite", 1.0),
            // a flight for cod lands by a beach with cod's water within 96 blocks only (BiomeWant.signNear)
            java.util.Map.entry("cod_beach_sea", 1.0),
            // a magma cube that fell off the rim is let go by the rim fight (CombatRules.cubeFallen)
            java.util.Map.entry("cube_rim_fallen", 1.0),
            // (25 Dec 2026) in deep lava under fire resistance with walls all round: a block against the wall, the dig from it
            // (LavaExit.stairCell); off until its drill
            java.util.Map.entry("lava_dig_foot", 0.0),
            // a wall's block goes on a dirt path, farmland, soul sand or mud too (CornerWallTask.lowTop)
            java.util.Map.entry("wall_on_path", 1.0),
            // a cube on a rim: lava more than three below the feet is a drop, no reason to let it be (CombatCommit.cubeLava)
            java.util.Map.entry("cube_low_lava", 1.0),
            // once low on air, the head stays out until the air is nearly full (WorldSurvivalChain.breathe)
            java.util.Map.entry("drown_breathe", 1.0),
            // (14 Dec 2026, a fault fix) a block's cell is also tested against where the server last put a mob, a slime or cube
            // off the ground 0.6 higher: a cube hopping into the next bridge cell was drawn 0.7 lower, the click went out, the
            // server refused the block and the buddy slid off the bridge's end (realfort-t2d r93), MovementHelper.obstruction
            java.util.Map.entry("place_late_box", 1.0),
            // (14 Dec 2026, a fault fix; critic-log 14 Dec 03:50) the ghast shelter stays seen only on a floor a ball does not break
            // (the block under resists 4.1 or more, or three solid under), judged again on the feet's cell each tick on the ground,
            // and after a refusal walks back only to such a floor: nine balls on the shield took a netherrack floor over a 28-deep
            // cavity (realfort-t2d r96), GhastShelterChain, GhastCover.floorHolds
            java.util.Map.entry("ghast_stay_floor", 1.0),
            // (14 Dec 2026, a fault fix) the floor under the feet is a sighting of its fortress when the scan has none: a crowd of 16
            // fortress blocks with an open face within 3 of it (the buddy's own one-wide bridge is none); a sweep walked minutes on
            // fortress floors the tracker never knew (realfort-bijt-proef r1, realfort-ghastvloer-proef r1), ObtainSweep.floorUnseen
            java.util.Map.entry("fortress_floor_sighting", 1.0),
            // (14 Dec 2026, a fault fix) blackstone on the walker's list, after every other block (it was off it since 6 Nov): a pillar
            // over the lava sea stopped with "no blocks" and 10 blackstone in the bag, and a ghast's ball pushed the buddy off it
            // (realfort-brug-proef r1), BaritoneSettingsScope.blackstoneLast
            java.util.Map.entry("walker_blackstone_last", 1.0),
            // (14 Dec 2026, a fault fix) way_out_trail for a blaze rod order's exit too: it only started under a DefaultGoToDimensionTask,
            // and the exit bridged over the lava sea till a ghast pushed the buddy off (realfort-brug-proef r1), WorldSurvivalChain.toOverworld
            java.util.Map.entry("way_out_blaze_exit", 1.0),
            // (14 Dec 2026, a fault fix) SeaStuck leaves the failed searches of a chase (GoalFollowEntity) out: a blaze chase's timeouts
            // sent a camp walk with its whole way found into three retreats, camp_stall dropped both spawners (realfort-vloer-proef r3)
            java.util.Map.entry("sea_stuck_no_chase", 1.0),
            // (14 Dec 2026, a fault fix) a kill task seated in a boat by the land gets out first: seated, the head and legs cannot reach a
            // mob behind, and a spider on the bank killed the buddy in its boat (realfort-zwem-proef r6), AbstractDoToEntityTask
            java.util.Map.entry("fight_leave_boat", 1.0),
            // (22 Dec 2026, a fault fix) out of a boat with a monster in its other seat, at sea too: no swing at it can land
            // (CombatBrain.leaveSharedBoat)
            java.util.Map.entry("boat_shared_leave", 1.0),
            // (22 Dec 2026, a fault fix) the water clutch counts no block as the landing whose top is above the feet already
            // (MLGBucketTask.landable)
            java.util.Map.entry("mlg_landable", 1.0),
            // (14 Dec 2026, a fault fix) a burn tick ("on_fire") no longer sends the buddy a step out of the fire: in a blaze fight it
            // stepped the buddy to and fro nine times in 24 s and cut the hiding and the run short (realfort-vloerzicht-proef r2), FireDanger.stepHit
            java.util.Map.entry("fire_step_no_burn", 1.0),
            // (14 Dec 2026, a fault fix, the critic's "simpler, and first") while the lava escape's path mines a block in its way the
            // mob defense keeps its hands off: no sword, no swing, no shield (a raised shield breaks nothing); a cube hit the buddy's back
            // nine times while one brick stood 40 ticks unbroken (realfort-ghastvloer-proef r4), LavaDig
            java.util.Map.entry("lava_dig_keep_tool", 1.0),
            // (22 Dec 2026, a fault fix) mining a way out with the feet in lava on a solid floor, the path stands on it: off the ground
            // a block takes five times as long (realfort-warden-proef r8, dead), LavaDig
            java.util.Map.entry(LavaDig.STAND_SWITCH, 1.0),
            // (14 Dec 2026; on since 15 Dec 2026 by the maintainer's word, with the shield down while it steers) a blow that throws the
            // buddy off a narrow stand over a drop or lava: the move keys that land it back on the stand, held in the air (KnockSteer;
            // brug-proef r1, ghastvloer-proef r4)
            java.util.Map.entry("knock_air_steer", 1.0),
            // (15 Dec 2026, a fault fix of knock_air_steer, on) an explosion's push arms the steer too, not only a fresh hurt: a
            // ghast ball blocked by the shield hurts nothing but its blast still pushes, and threw the buddy off a rim at a2 twice in
            // one day (realfort-t2f r48 and r63, look 271) and off one at b4 (t2e r156); KnockSteer.blastPush
            java.util.Map.entry("knock_blast_arm", 1.0),
            // (15 Dec 2026, the critic's change of 15 Dec; on since 19 Dec, after the day of Friday's version with it: 325 runs) the
            // cornered picks count a foe in reach only with a line to us, and a
            // bow mob in reach with a line that hit us may be the pick; contact behind a wall is no progress (CombatCommit.lineFacts):
            // a silverfish behind a copper block was fought through the block while a skeleton at 1.1 shot for 55 s (mobs12 r45)
            java.util.Map.entry("cornered_line", 1.0),
            // (21 Dec 2026, a fix, on) a creeper held with the shield up, unlit and low on charge: a mob in arm's reach that bit
            // within 30 ticks gets the hands, the shield back on the creeper when it lights (CornerBite; mobs19 r17: a zombie bit
            // 36 times from the side while the hold faced an unlit creeper behind a block)
            java.util.Map.entry("corner_bite", 1.0),
            // a run through water: one charged blow at the mob in reach that bit, the path paused for it (WetSwing, 23 Dec 2026)
            java.util.Map.entry("wet_run_swing", 1.0),
            // (23 Dec 2026, a fault fix) no pause for an inventory move and no boat got out in a run through water (RunWet)
            java.util.Map.entry("run_wet_clean", 1.0),
            // and on land no pause for an inventory move in a run (25 Dec 2026, a fault fix, RunWet.noPause)
            java.util.Map.entry("run_no_swap", 1.0),
            // (23 Dec 2026, a fault fix) a zombie outside does not end a pillbox from a witch whose top is on its way (CombatCommit.zombieHold)
            java.util.Map.entry("witch_box_zombie", 1.0),
            // (24 Dec 2026, minecraft-critic's third lever for the tridents) a run afloat sprint-swims to its shore by hand (ShoreDash)
            java.util.Map.entry("run_sprint_swim", 1.0),
            // (24 Dec 2026, a fault fix as minecraft-critic changed it) a run under way over open water turns for a shore on a trident's hit
            java.util.Map.entry("run_turn_ashore", 1.0),
            // (23 Dec 2026, a fault fix) the walk after salmon and cod leaves the fish in water shunned for a trident drowned (KillAndLootTask)
            java.util.Map.entry("fish_shun_walk", 1.0),
            java.util.Map.entry("fish_leave_far", 1.0),
            java.util.Map.entry("fish_leave_land", 1.0),
            // (23 Dec 2026, a fault fix) afloat, a drowned whose trident hit is run from at any armour, to a shore within 16 (TridentAshore)
            java.util.Map.entry("trident_ashore", 1.0),
            // (15 Dec 2026; on since 19 Dec, after the same day) a spot to land on from the air has the sky open over the five by
            // five round it, not over its own column alone (the buddy's Glide.openOverhead): no landing into a gap between crowns
            java.util.Map.entry("land_open_sky", 1.0),
            // (13 Dec 2026, the critic's (a) of 11 Dec in full) a poisoned run under 15 hp with the bar short of full may bite in a
            // shooter's line, with no melee foe within 6, nothing fast within 9, no lit creeper and no witch within 5 with a line
            // (CombatCommit.poisonBiteOpen): a run went 13 s from 10 to 1.8 hp poisoned with no bite and 56 beef in the bag
            java.util.Map.entry("poison_run_bite", 1.0),
            // (23 Dec 2026, a fault fix, as the critic changed it) that bite under 8 hp also with little poison to come, and for 5 s after
            // the poison: at 2 hp the witch shut the meal again and killed (CombatCommit.poisonLow, poisonJustOver)
            java.util.Map.entry("poison_after_bite", 1.0),
            // (23 Dec 2026, a fault fix, as the critic changed it) a bite of those begun goes on past a plain zombie or spider that comes
            // close, when the blows it can still bring leave a hp over; and a cut one starts the 5 s again, twice at most (BiteFinish)
            java.util.Map.entry("bite_finish", 1.0),
            // (23 Dec 2026, a fault fix, by the critic's number) a baby zombie counts there too: two bites dropped at 7.7 and 6.7 hp for one
            // whose blow takes 0.7, dead in the poison ten seconds later (hekseten9b-proef run 2)
            java.util.Map.entry("bite_baby", 1.0),
            // (the same day) no pillar begun while such a bite ends before the nearest melee mob is there (CombatCommit.perchAt)
            java.util.Map.entry("perch_waits_bite", 1.0),
            java.util.Map.entry("wither_before_cube", 1.0),
            // (17 Dec 2026, a fix) a corner fight goes on to the next wither skeleton in reach after a kill, also when all its blows
            // landed on the shield (CombatCommit.witherCornerNext): it ended there, and the pack's run began inside their reach
            // with the shield down. not on a rim, not with a shooter's hit on us lately. Off: only one that hurt us is next
            java.util.Map.entry("wither_corner_next", 1.0),
            // (17 Dec 2026, off, under test) a run from a wither skeleton pack with one in contact, whose own path is expected to
            // cost the hp left, turns into the corner fight at once (CombatCommit.packNoWay). 2: from exactly three within 6, one of
            // them within 3, at 16 hp or more no run begins, the corner fight in its place (contactThree)
            java.util.Map.entry("wither_run_turn", 0.0),
            // (13 Dec 2026) the nether top-up's gate by line and chase (none seeing or chasing within 18, none within 6, no blaze
            // within 3, a blaze's line only without fire resistance), a top-up under way stopped for one seeing us within 10
            java.util.Map.entry("nether_topup_sight", 1.0),
            // (11 Dec 2026, a fix of portal_passed_skip) the way home walks at a last used portal the exit passed over before it
            // builds a frame, given up after 2 minutes with no gain or 10 in all (PassedPortalTry): 7 frames built in 9 exit
            // give-ups with the base's portal standing, where the walk had got home in 3.5 and 7.5 minutes before
            java.util.Map.entry("portal_passed_try", 1.0),
            // (11 Dec 2026, a fix) a potion's take-out from the brewing stand with the bag full makes a slot free first
            // (BrewFireResistanceTask): 6.5 minutes 'Taking the potions' with the bag 36/36, a potion left in the stand
            java.util.Map.entry("brew_take_room", 1.0),
            // (11 Dec 2026, a fix of poison_eat) poison counts as fire for a meal: eaten at any bar short of full, a fight's bite
            // too (CombatRules.poisonHungryOn): three witch deaths in a day, each a poison splash taking 17-20 hp with no meal
            java.util.Map.entry("poison_hungry", 1.0),
            // (11 Dec 2026, the witch's prevention) under the ground of the overworld the bar is topped up to full while nothing
            // is near, above a reserve of 48 points (CombatRules.caveTopup): the witch deaths in caves came at saturation 0 to 1
            java.util.Map.entry("cave_topup", 1.0),
            // (30 Nov 2026, a fix) a bow, crossbow or trident in the main hand is swapped for a sword, pickaxe or empty slot
            // before the shield's held key, which drew the bow instead: every creeper blast that hurt in the bow hunt
            // (ShieldRaise.handClear)
            java.util.Map.entry("shield_hand_clear", 1.0),
            // (30 Nov 2026, a fix) on an order from a base the bag's iron or diamond pickaxe digs the rock: no stone pickaxes,
            // sticks or next pickaxe made on the way, no walk home for wood (BranchMineTask.baseDigs): the slime dig's stalls
            java.util.Map.entry("base_pick_digs", 1.0),
            // (30 Nov 2026, a fix) a night's wool hunt under way runs to its 3 wool, whatever a bed on the radius says
            // (NightPrep): 3.5 minutes of flipping between the order and the wool hunt, look 245
            java.util.Map.entry("night_wool_hold", 1.0),
            // (30 Nov 2026, off: test slijmhoogte) the slime dig at y 10, not at the gold mine's -17 (KillAndLootTask.slimeDigHeight)
            java.util.Map.entry("slime_dig_own", 0.0),
            // (30 Nov 2026, off: test slijmjacht) a slime below y 40 chased up to 64 above or below, not 40
            // (KillAndLootTask.chaseDy)
            java.util.Map.entry("slime_chase_deep", 0.0),
            // (30 Nov 2026, a fix) the home portal's site: a third pass 16 up or down and 24 blocks cut away when none is found
            // within 6 and 8 (HomePortal.site): a base on a peak had no site and fell back on single obsidian casts
            java.util.Map.entry("base_portal_site_wide", 1.0),
            // (1 Dec 2026, off) a resource of a forced dimension is fetched there first, not from strays the wrong dimension
            // shows (MineAndCollectTask): netherrack under the sea in the overworld held a nether bricks order 40 minutes. Off
            // after its smoke: the netherrack came from the nether, and then the smelt ran there too, with fuel fetched from
            // the overworld 20 times and the netherrack sent home again (steen2: 0 of 2 against 5 of 6 without it); the
            // fix wants the smelt at home first (his rule: all making at home)
            java.util.Map.entry("dimension_first", 0.0),
            // (1 Dec 2026, a fix) the buddy's full-bag throw (ObtainSafe.junkSlot) leaves what the task under way protects:
            // a nether bricks order threw its own netherrack (28 and 34 times) and nether bricks (9 and 8) as the barter's
            // junk and the blocks over 96, while the smelt and the mine had them protected (steen2, look of 1 Dec 02:00)
            java.util.Map.entry("junk_spares_protected", 1.0),
            // (1 Dec 2026, a fix) the walk home keeps the order's goods up to the count (KeepGoodsTask around Alto.baseHome's
            // walk): a cobblestone order climbed out of its shaft on its own 64, came home short three times and ended at the
            // mine (box 1, 3 of 13 cobblestone orders in a night)
            java.util.Map.entry("home_keeps_goods", 1.0),
            // (17 Dec 2026, a fix) no path puts a block where the buddy stands or looks out in its standing pillbox, and the way in by a
            // door with a block in it starts on top of that block (BlazePillboxTask.openCells, BlazePillbox.openDoor)
            java.util.Map.entry("pillbox_open_cells", 1.0),
            // (17 Dec 2026, a fix) the run's cover is out of the sight of every blaze within this, their fire's reach; 32 before
            java.util.Map.entry("run_cover_sight", 48.0),
            // (17 Dec 2026, a fix) the walk home that stalls below the bed with fewer blocks to place than the height left gets
            // them first (HomeWalkTask, HomeClimb): a base 65 blocks up was never reached, the pillar ended in the air with an
            // empty bag and the wander dug it down again (a real client's rounds of 15 Dec 2026)
            java.util.Map.entry("home_climb_blocks", 1.0),
            // (17 Dec 2026, a fix) a walk home that spends 15 s under the base (the guard's box and the cells below it) without
            // getting nearer to the bed goes up beside it (HomeWalkTask, HomeClimb.Under), not only after the walk's own stall:
            // one in eight walks home out of a mine stood there three minutes, the longest twenty-one
            java.util.Map.entry("home_under_base", 1.0),
            // (17 Dec 2026, a fix, read by the buddy: Obtain.spawnTap) an order that napped in a bed from its bag left the spawn
            // there, and the bed is taken back up: a death then ends at the world's spawn. home by day the base's bed is tapped
            java.util.Map.entry("home_spawn_tap", 1.0),
            // (1 Dec 2026, a fix, read by the buddy: Alto.noBallWanted) an order from a base asks the route for no slime ball: the
            // blind slime dig at y -17 is the bare playthrough's (steering 212); a lean base's blaze rod order dug 20 minutes at
            // y -17 in both runs of its smoke instead of going through the base's portal
            java.util.Map.entry("base_no_slime_dig", 1.0),
            // (1 Dec 2026, off: test akker) a wheat order with no ripe wheat block and no hay known for 7 game minutes plants a
            // field and harvests it (WheatField, WheatFieldTask): seeds from grass, a hoe, the bag's water bucket in a dug cell
            // (or a water source), a flat open 9x9 of dirt or grass outside the base's box, four rows round the water with an
            // empty row between, the ripe wheat harvested and sown again until the count; given up alive with no grass, hoe or
            // site, or with no wheat gained in 30 game minutes after the planting. 13 of 63 wheat orders (30 Nov) stalled 40
            // minutes with seeds in the bag and no grown wheat, no village near: the wheat task takes only hay or ripe wheat
            java.util.Map.entry("wheat_field", 0.0),
            // (1 Dec 2026, rule 213: all making at home as far as the base's stock allows) a nether bricks order from a base
            // (BricksHome, HomeSmeltTask): nether brick blocks mined only within 56 blocks of the buddy in the nether (a fortress
            // at the edge of view pulled the buddy across a lava sea); else the netherrack dug in the nether by the base's portal,
            // kept up to the need the whole way home, smelted only in the overworld within 24 blocks of the bed, in the base's own
            // furnaces (64 + 64 in two: 10.7 minutes, not 21.3) with coal from the base's chests, crafted into blocks there. On
            // 30 Nov 8 of 15 nether bricks orders came home and 7 stalled: furnaces made on the way, fuel trips, logs chopped by
            // hand; dimension_first moved the smelt into the nether and was turned off. Off: the order as before
            java.util.Map.entry("bricks_home", 1.0),
            // (1 Dec 2026, a fix) in lava or on fire, with no fire resistance and a potion of it at hand, the drink goes first and
            // is held to its end (FireDrink): the lava escape's stop, the mob defense (its weapon swap, shield and swings), the
            // way's hold for the blazes and the cut watch's back off no longer cut it. Knocked into a shallow lava pool by a
            // magma cube, the drink began four or five times in 5 s, none ended, and the buddy burned to death with four
            // potions in the bag (row E1111-1055.5, two of the three anchor runs read on 1 Dec)
            java.util.Map.entry("fire_drink_hold", 1.0),
            java.util.Map.entry("throw_hand_hold", 1.0),
            // (1 Dec 2026, steering 217, his word: fire resistance whenever it is needed, no longer kept for the spawner) with no
            // effect on, a blaze within 48 that has a line to the buddy while the buddy stands at an edge over lava or a lethal
            // drop is reason to drink (FireResRules.exposed). With the effect on a fireball does nothing at all, the push
            // included (LivingEntity.hurtServer returns for IS_FIRE before the knockback); the anchor's 19 'blaze' deaths of
            // 30 Nov to 1 Dec were falls into the lava sea off a bridge or a rim, none with the effect on. Off: a blaze within 16
            // or a burn, as before
            java.util.Map.entry("fire_drink_exposed", 1.0),
            // (20 Dec 2026, a fault fix) such a drink, once at the mouth, goes on when a step takes the edge or the sight away
            // (FireDrink.edgeHolds)
            java.util.Map.entry("fire_drink_edge", 1.0),
            // a fault fix of 20 Dec 2026: the tracker knows a bee nest though it may not be broken, so an order of honeycomb
            // goes to one (BeeNest)
            java.util.Map.entry("nest_known", 1.0),
            // a fault fix of 21 Dec 2026: a nest whose honey does not rise in four minutes of day is let go for another nest
            // or a search for one (BeeNest)
            java.util.Map.entry("nest_wait", 1.0),
            // a fault fix of 28 Dec 2026: a nest at no honey with no flower near or its exit shut is passed over at once (BeeNest)
            java.util.Map.entry(BeeNest.FLOWER_SWITCH, 1.0),
            // (28 Dec 2026, on since 29 Dec: a paired block, 29 of 36 home against 21) an order of honeycomb with no nest that fills in view for three minutes flies its line for
            // one (BiomeWant.NEST), and walks on after a line that saw none
            java.util.Map.entry(BiomeWant.NEST_SWITCH, 1.0),
            // (1 Dec 2026, a fix) a climb that times out is let off as sway on the rungs twice per cell within 30 s; the next
            // counts as a third failed move and the path goes round it (FailedMoves.forgiveClimb). Standing in a vine
            // on a ledge 7 blocks from the arrival portal, an ascend that had to place its block pressed nothing, and its 78
            // time outs in 20 minutes were all let off, so every replan from the cell took the same two ascends. Off: let off
            // always, as before
            java.util.Map.entry("climb_timeout_cap", 1.0),
            // (17 Dec 2026, a fix) down a hanging vine or ladder that ends on a floor is a move, whatever the height (MovementDownward).
            // Off: only with the floor two below, as before
            java.util.Map.entry("vine_down", 1.0),
            // (1 Dec 2026, a fix, rule 55) the first sea-stuck repeat of a blaze camp walk whose camp lies 10 or more below the
            // feet sends the walk down to the spawner's level first: the fortress floor when known on the buddy's side, else
            // firm ground at that level dug down to through the rock, its own cap 90 s with no step nearer (CampLevelFirst). A
            // one-wide bridge out from a rim ended 19 above the spawner over the lava sea; Baritone builds no way down, the walk
            // back came ten times from its tip, camp_stall dropped both spawners, and 7 runs of a day fell into the sea off it.
            // Off: the camp walk as before. Off since 1 Dec 2026 15:15: its smoke at the three worst places (b4, a2, a3) came home 6
            // of 12, no better than without it; at b4 it fired but found no level ground near the rim
            java.util.Map.entry("camp_level_first", 0.0),
            // (2 Dec 2026, a switched rule) the blaze camp walk takes the level route: once the feet stand 10 or more above the
            // spawner on the walk, a node over the lava sea more than 6 above the spawner costs ten times the sea's price
            // (CliffAvoidance.HIGH_SEA_NODE_COST), and the first sea-stuck repeat of such a walk drops the spawner as camp_stall
            // does (CampRouteLevel). The walk took the short high gap from a rim over the long level fortress bridge at the
            // three fortresses in the sea, ended on a tip high above the spawner, and waited two 90 s loops of camp_stall: 13
            // of 28 runs there home with 9 rods. Off: every sea node at one price, camp_stall alone gives the spawner up
            java.util.Map.entry("camp_route_level", 0.0),
            // (12 Dec 2026, a switched rule) a blaze camp walk that begins at most 6 above its spawner's level keeps near that
            // level: every nether node of its searches with the feet more than 5 above the spawner, land as well as sea, costs
            // the sea's twenty steps more (CampCeiling, CliffAvoidance.CEILING_NODE_COST). At fortress b4 the walk from a
            // portal at the spawner's own level climbed the rock mass between them to y 90-96 (land, no sea price), bridged
            // one wide at y 81 to a tip 18 above the spawner with no way down, and waited 90 s there in the ghasts' sight: 14
            // losses since 10 Dec, 5 of them knocks off that tip; a level way runs along the shore with one gap of about 12
            // onto the fortress's bridge. camp_route_level priced only the sea, and only once 10 above. The walk's start
            // height is logged with it off too. Off: no ceiling, as before. On since 21 Dec 2026 (brug2, with camp_refill)
            java.util.Map.entry("camp_ceiling", 1.0),
            // (4 Dec 2026, a switched rule) the blaze camp walk drops its spawner at the first sea stuck, as camp_stall does,
            // at any height and with any bag (CampSeaDrop): at a fortress whose spawners lie across the lava sea the walk
            // bridged out until the bag ran short, the walk back took it to the shore to try again, and camp_stall dropped
            // each spawner only after 90 s without coming closer (a2: both in about 7 minutes, a quarter of its runs stalled
            // with no rod). Off: the walk back alone, camp_stall gives the spawner up
            java.util.Map.entry("camp_sea_drop", 0.0),
            // (30 Nov 2026, fixes) the creeper hunt: a walk to a creeper that gains no block in 15 s sets it aside, the one walked
            // to keeps 8 of height (CreeperBowHunt.approachStalled); the dry give-up waits up to 2 minutes while a creeper is
            // engaged (giveUpWhy): the kruit2 smoke's two give-ups
            java.util.Map.entry("creeper_approach_watch", 1.0),
            // (7 Dec 2026, a fix, row E1207-0905.3) the height band of the creeper walked to is measured from where the walk began, so
            // a step up or down no longer flips the walk and the search's wander (CreeperBowHunt.approachRefY): a gunpowder order's
            // walks to creepers on a slope below flipped every 1-3 s and the wander led 50 blocks away (mobs1 run 14)
            java.util.Map.entry("creeper_approach_anchor", 1.0),
            // (27 Dec 2026, a fix, on) the same for the walk to a cell with the bow's line (CreeperBowHunt.seekAnchorOn): two creepers took turns for 69 s
            java.util.Map.entry("creeper_seek_anchor", 1.0),
            // (7 Dec 2026, fixes, row E1207-0905.3) the hunt reads a creeper's line by the bow's own test, so the bow is never held
            // at a creeper whose aim point a cave roof blocks (CreeperBowHunt.bowLineOn: mobs2 run 66, 7.8 minutes with no arrow);
            // a creeper set aside again stays aside twice as long, up to 8 minutes (asideGrowOn: mobs2 run 76, one cave group
            // set aside 21 times in 10 minutes)
            java.util.Map.entry("creeper_bow_line", 1.0),
            java.util.Map.entry("creeper_aside_grow", 1.0),
            // (8 Dec 2026, on: confirmed by the A/B block realfort-zicht, 90 pairs, home with 8 gunpowder A 54 B 67, z 2.08 against
            // 2.00, deaths 1 and 1) a creeper with no bow's line from where the buddy stands is shot from a stand cell 9 to 14 off
            // at the buddy's height that has the line, walked to, or set aside at once when none has; one below the band is
            // sought so from above (CreeperBowHunt.lineSeekOn: 666 set-asides for no line in 10 s against 557 kills, 5-8 Dec)
            java.util.Map.entry("creeper_line_seek", 1.0),
            // (8 Dec 2026, a fix, row E1208-1505.1) the creeper step's hand sprint turns the head like a mouse, at most 40 a tick and
            // 8 in the 4 ticks after a swing, the keys going the heading's way meanwhile (CreeperTurn): the one-tick turn of up to
            // half a circle right after a swing was all 17 of zicht's Aim Y flags. 0: the old turn
            java.util.Map.entry("creeper_turn_smooth", 1.0),
            // (20 Dec 2026, a fix) the step from a creeper counts the body's width and turns another way when the keys move it
            // nowhere (CreeperEscape.bodyPasses, stuck)
            java.util.Map.entry("creeper_body_width", 1.0),
            // a boat is boarded only after 3 s of steady client ticks since a freeze (Vulcan Timer A on the ride after one)
            java.util.Map.entry("boat_board_steady", 1.0),
            // (28 Dec 2026, a fix, on) and in place of those 3 s: only once the last fifty client ticks took a player's time together
            // (TickPace), a freeze from before the boat trip counted too
            java.util.Map.entry("boat_board_pace", 1.0),
            // (31 Dec 2026, a fix, on) how far out at sea a wander is counts over the ground, not the drop from the cliff it jumped
            // off (LandFrontier.distToDry)
            java.util.Map.entry("wander_dry_flat", 1.0),
            // (a fix of 1 Jan 2027) in the nether a block out of view hangs only if it was seen hanging (FloatingBlock.Seen)
            java.util.Map.entry("hang_in_view", 1.0),
            // (a fix of 1 Jan 2027) at home with no blaze powder the stand is looked into for fuel left in it (BrewRules.looksFirst)
            java.util.Map.entry("home_stand_fuel", 1.0),
            // (a fix of 1 Jan 2027) a mob in a cave under the open sea's bed is no target of a hunt from above (UnderSea)
            java.util.Map.entry("hunt_under_sea", 1.0),
            // (10 Dec 2026, a fix) a boarding in the water holds the jump and boards at once with the eyes under, a boarding given
            // up hits its boat back into the bag, and the walk to air breaks a boat over the feet first (BoatSink): the board
            // sank the buddy 14 s with no key held and left the boat over its head, and the buddy drowned at full health
            java.util.Map.entry("boat_board_sink", 1.0),
            // (8 Dec 2026, a fix, row E1208-2105.1) a mob let go of for lava by it again gets a longer ban each time, 60, 120, 240 s,
            // then the run or until it hits us (BanPolicy.lavaShore, Bans.banGrowing): a spider across a lava pit was walked at
            // again after each 60 s ban, seven times in nine minutes (wide1 r27). 0: 60 s every time
            java.util.Map.entry("lava_ban_grow", 1.0),
            // (8 Dec 2026, a fix, row E1207-2105.1) a drowned with a trident is priced as the shooter it is, by night, at a buddy
            // in water or once aggressive (DangerShadow.kindOf, MobThreat's row): mobs3 run 26, 14 tridents unseen by the meter
            java.util.Map.entry("drowned_trident", 1.0),
            // (8 Dec 2026, steering 213, row E1207-2105.1) the stocking pass of an order that stays in the overworld takes a second
            // shield when the base holds one, so the kit's spare is not made on the way (the buddy's Alto.pack): mobs3 run 47 walked
            // home through a cave's mob group for the spare's furnace and died
            java.util.Map.entry("base_pack_spare_shield", 1.0),
            // (28 Dec 2026, the player's word, on) and so does an order into the nether (Alto.packSpareShield)
            java.util.Map.entry("pack_spare_shield_nether", 1.0),
            // (28 Dec 2026, the player's word, on) the elytra and rockets go along only on an order that travels far: an item found by
            // its biome, or a place given 300 blocks or more from the bed (Alto.elytraFar)
            java.util.Map.entry("pack_elytra_far", 1.0),
            // (28 Dec 2026, the player's word, on) an order for apples or saplings takes a hoe from the base, or the iron and sticks
            // for one (the mod's pack), made by the leaves (MineAndCollectTask): two apples took about 400 leaves by hand. once it
            // is worn out, one of stone after another
            java.util.Map.entry("pack_leaf_hoe", 1.0),
            // (28 Dec 2026, the player's word, on) at the end of an order from a base, by its bed, what the pass took and the order did
            // not use goes back into the chest it came from (GiveBackTask); a worn tool and what is worn or in the off hand stay
            java.util.Map.entry("base_give_back", 1.0),
            // (29 Dec 2026, a fix to it, on) an order from a base given up on a hunt (creepers, a wheat field, slimes, an animal) goes home
            // first, as one given up on its line does, and gives the unused kit back there (the mod's Obtain.givesUpHome)
            java.util.Map.entry("base_giveup_home", 1.0),
            // (29 Dec 2026, a fault fix, on) the climb beside the base counts the way out from under it up to the bed's level
            // (HomeClimb.detour): the last four blocks under the floor looked free, and a vine there held a run for 38 minutes
            java.util.Map.entry("home_climb_under", 1.0),
            // (29 Dec 2026, a fault fix, on) honeycombs shorn off a nest are fetched from the foot of its tree (WalkCost.DROP_BUDGET_COMB)
            java.util.Map.entry("nest_drop", 1.0),
            // (29 Dec 2026, a fault fix, on) honeycombs in water are swum for, like gunpowder (ItemPickupRules.worthSwimming)
            java.util.Map.entry("swim_comb", 1.0),
            // (29 Dec 2026, a fault fix, on) a hunt for drops leaves young animals be, they drop nothing (KillAndLootTask.givesLoot)
            java.util.Map.entry("loot_no_baby", 1.0),
            // (29 Dec 2026, a fault fix, on) a shorn nest that gives no honey through a whole wait of clear day is let go for the order (BeeNest.empty)
            java.util.Map.entry("nest_shorn_empty", 1.0),
            // (29 Dec 2026, on) cut copper, its stairs, slabs, grate and chiseled block, waxed or not, are made at a stonecutter: four
            // waxed stairs take 9 copper and one honeycomb there, 72 and four at the table (Stonecut)
            java.util.Map.entry("copper_stonecut", 1.0),
            // (8 Dec 2026, a fix, row E1207-0905.3) gunpowder in water is swum for like the kit's pieces (ItemPickupRules.worthSwimming):
            // mobs3 runs 55 and 86 left 3 of 8 drops in the water, skipped by the pickup and the hunt's fetch alike
            java.util.Map.entry("swim_gunpowder", 1.0),
            // (12 Dec 2026, a fix) ink sacs in water are swum for too: a squid's drop always lands in water, and the wide draw's
            // glow_ink_sac 16 (wide3 r52) left 10 of 16 drops there, ItemPickupRules.worthSwimming
            java.util.Map.entry("swim_ink", 1.0),
            // (12 Dec 2026, a fix, row E1212-0905.1) a resource task the bag can make on the spot takes from a known container
            // only within ContainerSkip.CRAFT_NEAR: a boat's 5 planks were fetched from the base's chest 351 and 462 blocks back
            // with 6 logs and a table in the bag, and the order began again from home (wide3 r24, r25; ContainerSkip.farForCraft)
            java.util.Map.entry("craft_held_over_chest", 1.0),
            // (8 Dec 2026, a fix, row E1208-0305.1) the creeper the bow is on stays the bow's out to 18 blocks, so a creeper about
            // 16 off no longer flips the plan between the bow and the walk every tick (CreeperBowHunt.kept)
            java.util.Map.entry("creeper_bow_keep", 1.0),
            // (8 Dec 2026, a fix, rows E1202-1505.3 and L255) in the last nether portal's blocks the way home stands still until the
            // crossing, instead of the walk to the cell stepping out again (DefaultGoToDimensionTask.lastStandOn): realfort-t1w r14
            java.util.Map.entry("portal_last_stand", 1.0),
            // (9 Dec 2026, a fix) a portal kept as the way out whose portal blocks went out with its obsidian frame standing (a
            // ghast's ball) is lit again with flint and steel before a frame is built from the bag, by the rods' way out and by
            // the way to the overworld (PortalRelight): the new frame's overworld end came out 1170 blocks from the base. 0: the
            // portal is forgotten and a frame built
            java.util.Map.entry(PortalRelight.SWITCH, 1.0),
            // (8 Dec 2026, a fix, row L255) under the base's ground a failed search of any kind counts toward the base guard's
            // give-way, so blocks may go into the box's air to climb out (BaseGuard.underOn): realfort-t1v r29
            java.util.Map.entry("base_under_give_way", 1.0),
            // (8 Dec 2026, a fix) the shear task's shears go into the hand before the swing on its own blocks, a block that breaks
            // at once too, and glow lichen and large fern are on the shears' list (ShearHand): glow lichen 0 of 9 in a sweep from a
            // base, 141 lichens broken with a pickaxe or a sword
            java.util.Map.entry(ShearHand.SWITCH, 1.0),
            // (8 Dec 2026, a fix; read by the buddy, Alto.noSafeWay) an order whose only way is one the buddy keeps off ends at once,
            // given up alive with the reason (NoSafeWay): tall grass and large fern never drop themselves, the netherite upgrade
            // template is a bastion's, a village's potatoes and beetroots are not ripe; each stalled 40 minutes in a sweep from a base
            java.util.Map.entry(NoSafeWay.SWITCH, 1.0),
            // (8 Dec 2026, a fix) kelp within two blocks of the water's top is broken from the surface past the ocean rule, and its
            // drops are picked up at the water's top (KelpReach); deeper kelp and every other block keep the ocean rule
            java.util.Map.entry(KelpReach.SWITCH, 1.0),
            java.util.Map.entry("creeper_dry_engaged", 1.0),
            // (1 Dec 2026, a fix) a creeper shot or struck dead starts the dry clock again (CreeperBowHunt.dryKillOn)
            java.util.Map.entry("creeper_dry_kill", 1.0),
            // (17 Dec 2026, a fix) the dry give-up waits for the dark when nightfall is within five minutes or just past
            // (CreeperBowHunt.waitsForDark)
            java.util.Map.entry("creeper_dry_dusk", 1.0),
            // (1 Dec 2026, a fix) a kill task right on top of its mob with no shot and a walk child live counts as the stuck wait
            // (WaitCap.stuck): the cap's approach, then the ban; a drowned's 20 s of free hits, akker2 A run 7
            java.util.Map.entry("keep_child_stall", 1.0),
            // (1 Dec 2026, a fix) a remembered fortress handed to the old search stays its own within 128 blocks, the third
            // take-back gives it up (ObtainSweep.HandOver): the 64-block line crossed once a second at a3, vuur2 runs 3 and 9
            java.util.Map.entry("sweep_hand_keep", 1.0),
            // (2 Dec 2026, a fix) the walk to a remembered fortress keeps its closest distance across a gap (another chain at the
            // wheel) and ends at the third gap in a row with no new closest (ObtainSweep.WalkClock): the sea-stuck retreat took
            // the buddy back from its bridge tip every 30 s for 20 minutes at b6, each walk out a "gain" on a best begun again
            java.util.Map.entry("sweep_walk_gaps", 1.0),
            // (2 Dec 2026, a fix) a chunk's biome for a biome search is read at the top of its column, not at y 1, where 26.3
            // has the cave biomes (SearchWithinBiomeTask.biomeAt: the cocoa search's jungle, the desert temples' desert)
            java.util.Map.entry("biome_surface", 1.0),
            // (a fix of 2 Dec 2026, on) the sweep's cell walk keeps a waypoint's best distance across a break after the first two
            // (NetherSweepPlanner): a sea_stuck retreat every 30 s no longer reads the walk back as progress, so a waypoint across
            // a lava sea is given up after 20 walking seconds no closer (b6, 17 min on the same rim after sweep_walk_gaps)
            java.util.Map.entry("sweep_cell_gaps", 1.0),
            // (a fix of 25 Dec 2026, on) a second sea-stuck walk back from the same stand drops the sweep's waypoint, as
            // sea_stuck_drop_chunk drops a chunk (WorldSurvivalChain.sweepDropOnRepeat, NetherSweepPlanner.dropWaypoint)
            java.util.Map.entry("sweep_stuck_drop", 1.0),
            // (26 Dec 2026, a fix) the same for the walk to a sighted fortress: parked at once on the second walk back from the same
            // stand, not after a minute of the same (ObtainSweep.stuckAgain)
            java.util.Map.entry("sweep_stuck_park", 1.0),
            // (3 Dec 2026, a fix) a spawner the old search dropped takes its cell with it, as bricks seen there do
            // (NetherSweepPlanner.dropFortressNear): at the lava-sea forts the sweep had never seen the fortress, so after the
            // drop it went on walking the dropped fortress's own cell, 8 to 12 of its 13 minutes over the same bridge to the stall.
            // off since 3 Dec 2026 15:40: its proef on all fifteen fortresses died 7 of 28 (5 wither skeletons) against 2 of 41
            // for the version without it on the same server and hours
            java.util.Map.entry("sweep_drop_cell", 0.0),
            // (3 Dec 2026, a fix) a second timed-out search for a block within 6 of the last one, within two minutes, takes the
            // patch's known cells out for five minutes (MineAndCollectTask, NoPathScope.clusterRepeat): one cell at a time, a
            // cluster of obsidian 117 below a lake kept the buddy afloat among drowned (six deaths), soul sand got 405 bans
            java.util.Map.entry("nopath_cluster", 1.0),
            // (31 Dec 2026, a fix) the third timed-out search in a row from the water's top for a block under that water takes all
            // that is known under water out for five minutes (MineAndCollectTask, NoPathScope.WaterTopRow): on a wide river, which
            // the ocean rule does not cover, the buddy floated from iron to iron for four minutes, 43 bans
            java.util.Map.entry("water_top_scope", 1.0),
            // (3 Dec 2026, a fix) in the nether, two or more wither skeletons on the buddy's floor within 8 with a line to it, the
            // nearest 1.5 blocks or more closer by its own feet over the last second: the run starts then, from nothing
            // committed or from a fight on something else (a cube it cannot reach, a blaze), not at 4 (PackRunEarly). In the
            // anchor deaths the pack closed from 7-13 blocks while the buddy stood, and two or three blows and the Wither
            // effect landed in the 0.6 s between the run's start at 4 and the sprint. A lone wither skeleton keeps its fight
            // at 4, a pack that is not closing (across a fence, on a parallel bridge) starts nothing. Off: the run at 4
            java.util.Map.entry("pack_run_early", 1.0),
            // (19 Dec 2026, a fault fix, on) a wither skeleton the buddy ran from that comes after it alone is fought from 4 blocks like
            // any lone one, not from its first blow (CombatCommit.witherComing)
            java.util.Map.entry("wither_ran_lone", 1.0),
            // (19 Dec 2026, a fault fix, on) a pack of wither skeletons the buddy ran from that closes in again is run from again, twice
            // in three minutes at most (CombatCommit.packEarly); off: not for three minutes, the buddy waits for its blow
            java.util.Map.entry("pack_run_again", 1.0),
            // (26 Dec 2026, a fix, on) an angry zombified piglin on its way to the buddy counts for the danger meter and keeps a run from being clear
            // before its first blow (PiglinPack); never for a swing
            java.util.Map.entry("zp_pack_seen", 1.0),
            // (26 Dec 2026, a fix, on) from three or more of them the buddy runs at any hp while there is a way out (PackWayOut), in place of
            // the corner fight down to the flee line
            java.util.Map.entry("zp_pack_run", 1.0),
            // (26 Dec 2026, a fix, on) the shield up and turned to the nearest of such a pack before its first blow, no swing (PiglinPack.Guard)
            java.util.Map.entry("zp_pack_guard", 1.0),
            // (26 Dec 2026, a fault fix, on) an angry zombified piglin beside another is no calm bystander: the sword, not the pickaxe (PiglinPackWatch.oneFight)
            java.util.Map.entry("zp_pack_blade", 1.0),
            // (26 Dec 2026, a fix, on) a fight with such a pack is stood out where rock covers the buddy, no walk out to a target (PiglinPack.Stand)
            java.util.Map.entry("zp_pack_stand", 1.0),
            // (27 Dec 2026, a fix, on) with such a pack after the buddy and no blow yet the task under way does not walk nearer to it: back over the
            // own trail out of their sight, or still on a ledge above them (PackAway)
            java.util.Map.entry("zp_pack_away", 1.0),
            // (28 Dec 2026, a fix, on) not over a trail that passes a zombified piglin not counted in the pack, and no farther once one comes to it (PackAway.passes)
            java.util.Map.entry("zp_pack_trail_clear", 1.0),
            // (27 Dec 2026, a fix, on) from such a pack 4 to 12 blocks off and closing, with the way out open, the run begins before the first blow
            // (PiglinPack.Early)
            java.util.Map.entry("zp_pack_early", 1.0),
            // (27 Dec 2026, off, for a trial) the way out from such a pack has to win from the calm zombified piglins about too (PiglinPackWatch.facts)
            java.util.Map.entry("zp_pack_others", 0.0),
            // (27 Dec 2026, a fault fix, on) no pillar is begun with one of such a pack within 6 blocks (CombatCommit.perchAt)
            java.util.Map.entry("zp_pack_no_perch", 1.0),
            // (27 Dec 2026, a fix, on) every task's path costs four times as much within 6 blocks of a known pack, so it goes round where it can
            // (Favoring.crowd); a committed run has its own price
            java.util.Map.entry("zp_pack_price", 1.0),
            // (27 Dec 2026, a fix, on) no way down to within 4 blocks of one of a known pack: the path is looked for anew, two minutes in a row at
            // most (PackAway.refuse)
            java.util.Map.entry("zp_pack_no_descent", 1.0),
            // (27 Dec 2026, a fault fix, on) an angry zombified piglin the buddy fought is dead and another one after the buddy is within 3: the fight goes on with that
            // one, struck or not, and the guard stays open for the last two of a pack (PiglinPack.next)
            java.util.Map.entry("zp_pack_next", 1.0),
            // (27 Dec 2026, a fault fix, on) a run from such a pack is not broken off for the step out of a fire or the drink for a burn, over 8 hp and out of
            // lava (PiglinPack.runKeepsWheel)
            java.util.Map.entry("zp_pack_run_wheel", 1.0),
            // (27 Dec 2026, off, for a trial) a pack with no way out from it is fought from a slot in the rock, over a sill (PackNotch)
            java.util.Map.entry("zp_pack_notch", 0.0),
            java.util.Map.entry("zp_pack_notch_first", 0.0),
            // (27 Dec 2026, off, for a trial) with no slot in the rock either: from a pillar of two begun before they are here (PackPillar)
            java.util.Map.entry("zp_pack_pillar", 0.0),
            // (off: a test of 19 Dec 2026, RimWither) a run on a rim does not stand still behind the shield for a wither skeleton that
            // hit it, but for one blow whose knock would leave the rim
            java.util.Map.entry("rim_wither_run", 0.0),
            // (19 Dec 2026, off) a run from wither skeletons that is clear at 12 blocks goes on while one is still after the buddy (listed
            // within 16 in the last 2 s), 6 s at most (CombatCommit.shakes)
            java.util.Map.entry("wither_run_shake", 0.0),
            // (3 Dec 2026, a fix) a blow the shield took is put on the nearest melee foe in reach, and counts as a hit of that
            // foe for the fight's takeover (CombatCommit.takeover): a wither skeleton stood at 0.6-1.0 for 7 s, its blows on the
            // shield, while the fight kept a magma cube it could not reach as its target. Off: only a blow that hurt counts
            java.util.Map.entry("shield_takeover", 1.0),
            // (3 Dec 2026, a fix) a fire resistance drink waits while a melee foe with a line is within 6, and during a committed
            // run while one is within 12 (FireResRules.contactHolds); in lava, burning, or at an edge in a blaze's sight it goes
            // down as before. In an anchor death the drink went down with a wither skeleton at 0.9: 1.6 s at a fifth of the
            // speed with no shield. Off: the drink whatever the fight is doing
            java.util.Map.entry("drink_hold_contact", 1.0),
            // (25 Dec 2026, a fix) that hold stays on a burn too while more than 40 ticks of the effect are left
            // (FireResRules.burnPresses): the fire takes nothing then. An anchor run ran through soul fire with 88 ticks left and
            // drank with two wither skeletons 4 off: two blows in the drink, dead. Off: any burn drinks
            java.util.Map.entry("drink_hold_effect", 1.0),
            // (10 Dec 2026, a fix) a drink or a meal waits while the shield is in use, from the tick it is raised: the edge drink
            // pressed through the shield's four rising ticks and its stop dropped the shield on the fifth, 3 to 4 times a second,
            // so the shield never blocked a blaze in contact on a rim (FoodChain.shieldUp). Off: only while blocking, as before
            java.util.Map.entry("drink_shield_rising", 1.0),
            // (off: steering 215's long legs, the critic's change of 2 Dec 2026) a wander of the mine task for a block that grows
            // in some biomes only (BiomeWant: red sand, cactus, acacia, cherry, jungle wood, cocoa, bamboo, melon, mangrove, dark
            // and pale oak) lets the buddy fly to look for it with the packed elytra (the buddy's FlyHome, scout): over the
            // loaded chunks for a column showing the block in its biome, in square legs out from where the walk went, landed
            // by the block seen; rockets kept for the way home; once an order, by day, with no thunder
            java.util.Map.entry("fly_scout", 0.0),
            // (off: the critic's change of 9 Dec 2026) a wander for a block that grows in some biomes only (BiomeWant) keeps to
            // the explore's rings for 12 game minutes of the order's wandering for it, then goes out along one heading
            // (BiomeLine): outward from the base through the buddy, or toward the warm side seen (away from the cold) for jungle,
            // acacia, bamboo, melon, cocoa, mangrove, cactus and red sand, toward the mountains and off the sea for cherry and
            // pale oak; the explore aims 1024 blocks ahead on it, and 1024 further within 64. The rings alone stood a median
            // 1057 blocks from the base after 40 game minutes, inside the base's temperature band. The pass takes the scout's
            // rockets for such an order (the buddy's FlyHome)
            java.util.Map.entry("biome_line", 0.0),
            // (off: the critic's change of 9 Dec 2026) an order from a base for a block that grows in some biomes only
            // (BiomeWant) flies the order's line once its rings have had their time (BiomeLine's rings and bands run for it
            // with biome_line off too, the walk then keeping to the rings): out along the line's heading (the warm oceans left
            // out of the warm band), 200 blocks to the side, and back toward the base on the parallel line; as far out as the
            // rockets allow with the way home's kept all along, all of it down by 17:30, not flown under 600 out; the out leg
            // ends at 300 blocks of sea; the cruise at y 160 or more, an unloaded column ahead counted as high ground, no
            // rocket while less than 64 blocks ahead are loaded; landed by the block seen, the autopilot again only once the
            // buddy stands; nothing seen, the walk goes on from the back leg's landing (the buddy's FlyHome and FlyLine). The
            // pass takes the scout's rockets for such an order. The scout's spiral, flown 1000-1150 out, never met a cherry
            // grove, a desert or badlands (fly_scout, 3 Dec), nor did the rings in 40 game minutes inside the base's
            // temperature band. On since 11 Dec 2026 by his word (the block vlieglijn ended inconclusive by a hair: 41 of 88
            // far-biome orders home flying against 31 walking, z 1.96 of 2.00, no harm): with an elytra and rockets at hand the
            // buddy flies out to a far biome; without them (FlyHome.scoutNo: elytra and rockets above the reserve) it walks
            java.util.Map.entry("fly_line", 1.0),
            // (31 Dec 2026, off: its test runs) more rockets for a block of a few far biomes, so the line flies out up to 6000 instead of
            // about 3710 (FlyHome.FAR_ROCKETS)
            java.util.Map.entry("line_far", 0.0),
            // (20 Dec 2026, off: the critic's change of 20 Dec) with fly_line, the minutes of rings after which the flight may leave,
            // the day and the rockets allowing, rather than after all twelve (BiomeLine.FLOOR_SWITCH); 0 as before
            java.util.Map.entry(BiomeLine.FLOOR_SWITCH, 0.0),
            // (13 Dec 2026, off: the critic's change of 13 Dec) with fly_line, a line that got going and saw nothing gives the
            // order up only after a second whole line: home to the base's bed, the rockets restocked there from its chests,
            // by the bed (asleep at night) until a take-off window with day for a whole line, then out at 90 degrees to the first
            // line, toward the side whose strip held more of the target's land (BiomeLine.Line.second; the buddy's FlyHome and
            // Obtain). Offline on the rig's seed a second line so turned reached the biome in 45% of 421 cases against one
            // line's 35% (P7b, BiomeSearchPatternDryCheck); it needs a base with rockets for both lines (192 each)
            java.util.Map.entry("fly_second_line", 0.0),
            // the flight for cod may leave after three minutes of rings with no water seen that cod lives in (BiomeLine.codEarly)
            java.util.Map.entry("cod_line_early", 1.0),
            // (on: the places, 15 Dec 2026; a place given with an order brought 29 of 30 far-biome orders home against 14
            // of 30 searched) an order given no place, for a block that grows in some biomes only
            // (BiomeWant), heads for the nearest place of such a biome the buddy has seen (the buddy's Places: the surface biome
            // of every chunk loaded, whatever the buddy does, kept per server and dimension), through the same seam as a place
            // given with the order (BiomeLine.give), which always wins. Only within about 3750 blocks of the order's base: the
            // line flown with the pass's 192 rockets reaches about 4050 out with the way home kept, and goes 300 past a place
            java.util.Map.entry("places_known", 1.0),
            // (off) with fresh_run on, the places the buddy has seen are kept from run to run, not forgotten with the run's
            // other memories at its first order: a second visit to a world put back as it was
            java.util.Map.entry("places_keep", 0.0),
            // (1 Dec 2026, a fix) a cell of a portal site given up at home that is still obsidian after 30 s of mining is left
            // (ConstructNetherPortalBucketTask.salvageCellStuck): 13 minutes by one block, portallava run 15
            java.util.Map.entry("salvage_cell_cap", 1.0),
            // (1 Dec 2026, a fix) the stocking pass takes the brew's makings before the lava buckets of a cast at home
            // (PackFromBaseTask.moreFirst): ten buckets filled the bag, the brew was skipped, the gold trade ran out the time
            java.util.Map.entry("pack_more_first", 1.0),
            // (1 Dec 2026, a fix) the heal stand never begins afloat: to the nearest dry land first (CombatBrain.healStand); a heal
            // began afloat among four drowned, akker2 A run 5
            java.util.Map.entry("heal_ashore", 1.0),
            // (22 Dec 2026, a fault fix, on) with a witch within 24 that land is 16 or more from it and no nearer than the buddy is, else
            // a swim away for up to 15 s, and no cover begins afloat meanwhile (WitchShore)
            java.util.Map.entry("heal_ashore_witch", 1.0),
            // (2 Dec 2026, a fix) one colour of wool with a gettable dye and no sheep of it in sight is crafted from white wool
            // and the dye (CollectWoolTask.dyeCraft): light blue wool and pink carpet stalled 40 minutes, verf smokes
            java.util.Map.entry("wool_dye_craft", 1.0),
            // (21 Dec 2026, a fix) that wool is dyed from any other colour, not from white alone (CollectWoolTask.dyeAny)
            java.util.Map.entry("wool_dye_any", 1.0),
            // (24 Dec 2026, fixes) an order of wool, a bed, carpet or banner takes shears from the base, or the iron for a pair (the mod's
            // pack, CollectWoolTask); and a colour without a dye to make (brown, black, gray) is shorn again from the same sheep as
            // the wool grows back (CollectWoolTask.shearWait)
            java.util.Map.entry("wool_shears", 1.0),
            java.util.Map.entry("wool_shear_wait", 1.0),
            // (23 Dec 2026, a fix) green, lime and cyan wool: the dye's raw cactus is looked for before the wool while no sheep is in
            // sight, so the order's one flight leaves in time (CollectWoolTask.cactusFirst)
            java.util.Map.entry("wool_cactus_first", 1.0),
            // (7 Dec 2026, fixes, row E1207-1505.1) a dyed bed: the world's beds taken are the order's colour only (CollectBedTask), and
            // a bed's endless wool count is dyed three at a time (CollectWoolTask.dyeTarget): 9 of 9 dyed bed orders of the final
            // sweep stood 40 minutes between the base's red bed in a chest and white sheep for 999999 white wool
            java.util.Map.entry("bed_own_colour", 1.0),
            java.util.Map.entry("wool_dye_step", 1.0),
            // (30 Nov 2026, a fix) the body's cells at a fire hit kept out of the paths for 30 s (WorldSurvivalChain.burnt):
            // the wander walked back through the same burning cell 16 times in 90 s, look 246
            // off since 30 Nov 12:35: the anchor's smoke with it on had 5 dead in 7 runs (3 running off from wither skeletons),
            // the same jar without it 1 in 13; its avoid list re-applies the task's whole behaviour mid-fight (a guess)
            java.util.Map.entry("fire_avoid_cells", 0.0),
            // (30 Nov 2026, a fix) the creeper hunt fetches gunpowder lying within 64 (across plus 4 a block of height) when no
            // creeper threatens; the pickup's own budget of 32 left a kill's drop lying (CreeperBowHunt.dropWorthFetch)
            java.util.Map.entry("creeper_drop_fetch", 1.0),
            // (30 Nov 2026, off: test kruitdag) by day the creeper hunt walks to a creeper the client tracks at any height
            // (CreeperBowHunt.approachDy)
            java.util.Map.entry("creeper_day_below", 0.0),
            // (30 Nov 2026, a fix) a portal the way out of the nether passed over counts for no pick this run, so the way home
            // finds another or builds one from the bag (EnterNetherPortalTask.passedOver): look 247
            java.util.Map.entry("portal_passed_skip", 1.0),
            // (15 Dec 2026, a fix of portal_passed_skip, on) a passed portal is free again once the feet stand within 3 of one of
            // its live cells: the trail home brought the buddy to it and the pick skipped it for 11 minutes, a new frame built on
            // top of it, a stall with 9 rods (realfort-t2f r64, look 270); EnterNetherPortalTask.clearPassedNear
            java.util.Map.entry("portal_pass_clear", 1.0),
            // (30 Nov 2026, off: test schuilen) the ghast shelter counts only a ghast that can shoot: within 4 of the buddy's
            // height, charging, or a fireball near in the last 6 s (GhastCover.canShoot): look 248
            java.util.Map.entry("ghast_can_shoot", 0.0),
            // (30 Nov 2026, a fix, his rule: the base first) the mine with no pickaxe above wood takes an iron, diamond or
            // netherite one from a container it knows before a stone one is made (BranchMineTask.pickFromContainer)
            java.util.Map.entry("pick_from_base", 1.0),
            // (30 Nov 2026; on since 1 Dec 2026, confirmed by test omweg: home with 8 nether wart at fort 6 A 7, B 16 of 20 pairs, z
            // 2.71) the way back to the portal stuck over the lava sea walks back the way the buddy came in the nether (WayOut, the
            // critic's change of 16:55)
            java.util.Map.entry("way_out_trail", 1.0),
            // (27 Dec 2026) within 24 of the portal on the way out, with the blocks for it, a bridge at the plain price (WayOut)
            java.util.Map.entry("last_bridge_plain", 1.0),
            // (27 Dec 2026) the walk back over the way in goes straight to a later point where checked ground leads there (TrailHop)
            java.util.Map.entry("trail_hop", 1.0),
            // (27 Dec 2026) stuck over the lava sea within 24 of the portal on the way out, with the blocks for it: the sea at a plain
            // edge's price until across (LastCross)
            java.util.Map.entry("last_sea_cross", 1.0),
            // (30 Dec 2026, a fault fix, on) on that last way with the portal straight below: a fall of up to 10 onto its frame or
            // platform, leaving 12 hp or more (LastCross.askDrop, MovementDescend.portalDrop)
            java.util.Map.entry("portal_drop", 1.0),
            // (23 Dec 2026, a fault fix, on) the way out keeps the points over the lava sea too, the buddy's own bridge, and a miss on
            // it goes on to its far bank (WayOut, TrailBackTask.after)
            java.util.Map.entry("way_out_bridge", 1.0),
            // (23 Dec 2026, a fault fix, on) the walk back over the way came in, where not tried yet, begins as soon as the exit has passed
            // the portal over: 2 of 7 second portals in six days were built without it (WorldSurvivalChain.wayOutStill)
            java.util.Map.entry("way_out_passed", 1.0),
            // (steering 68; on since 1 Dec 2026, confirmed by test fortzoek: home with 9 blaze rods from a base A 40, B 52 of 60
            // pairs, z 2.83, deaths A 9, B 6) the fortress search sweeps the nether in regions round the portal, the nearest
            // first, with a memory per server (CollectBlazeRodsTask), in place of the old wander
            java.util.Map.entry("fortress_sweep", 1.0),
            // (29 Nov 2026, a fix) the pass and the store open a base's container from a cell a player stands in, within reach and
            // with a clear ray to a face, never from on top of it unless no other cell will do (BaseStand, ContainerStand): the walk
            // to the cell on top dug through a floor, and the middle chest of a stack had no way at all, two minutes a chest
            java.util.Map.entry("base_open_any_side", 1.0),
            // (29 Nov 2026, a fix) during an order from a stocked base no block within 16 of its bed is broken or placed, in the
            // overworld, but for the ore of the ordered item (BaseGuard, set and cleared by the buddy with the order): the walk to
            // a chest dug through a floor and let a lava farm's fire in
            java.util.Map.entry("base_no_break", 1.0),
            // (29 Nov 2026, a fix) the stocking pass takes the loadout from each container as soon as it has looked into it, a
            // better piece from a later one, and passes over a container whose walk gives up or that is not open after 15 s
            // (BasePack.next with upgrade, BasePack.passOver): the pass that read every chest first read 12 of 114 and took nothing
            java.util.Map.entry("base_pack_as_it_goes", 1.0),
            // (20 Dec 2026, a fix) that clock counts only ticks that bring the buddy no closer and starts again after a flight, and
            // a container passed over is asked once more at the end (BasePack.WalkClock, PackFromBaseTask.askAgain)
            java.util.Map.entry("pack_pass_again", 1.0),
            // (29 Nov 2026, a fix) fire in a cell the body is in, or a hit by fire with fire beside it, makes the survival chain
            // step out to the nearest cell out of the fire at once, the dunk after it (FireDanger, FireStep): with the head in
            // a fire by a ceiling hole and no bucket, 23 hits in 14 s took the buddy from 20 to 2.3 health
            java.util.Map.entry("fire_is_danger", 1.0),
            // (29 Nov 2026, a fix) with legitMine, a block of the anti-xray's hidden kinds (AntiXray: glowstone, nether bricks,
            // magma, bone blocks, raw ore blocks, the ores) is a target only with a face open to air, a fluid or a see-through
            // block, in the tracker's scan, at its hand-out and in MineAndCollectTask's pick; one that turns into another solid
            // block unbroken is out for the run: an order for glowstone dust chased 975 fakes in netherrack in 39 minutes, no dust
            java.util.Map.entry("exposed_targets_only", 1.0),
            // (29 Nov 2026, a fix) a portal that stands is used, one is built only when there is none: the block tracker reads the
            // loaded chunks round the feet for nether portals at every scan, not only baritone's chunk cache, and the way to the
            // nether begins no build before the tracker's first look for portals (up to 3 s); a build logs why no portal counted
            // (BasePortal, DefaultGoToDimensionTask): a lit portal by the base went unseen in about half the anchor runs and the
            // buddy built its own beside it
            java.util.Map.entry("base_portal_known", 1.0),
            // (29 Nov 2026, the maintainer's rule, no A/B choice) the portal of an order into the nether from a stocked base is
            // made at home before the buddy sets out: with no portal within 48 blocks of the bed, a frame of the bag's ten
            // obsidian, else a cast from the lava buckets the stocking pass takes from the base (as many as the obsidian leaves
            // short, the obsidian in the frame's sides first) with its water bucket and flint and steel, on firm ground near the
            // bed outside the base guard's box, lit; only then the world. the way into the nether walks back to that portal, and
            // the route asks no obsidian while it stands (HomePortal, HomePortalTask, PackFromBaseTask.afterLooks)
            java.util.Map.entry("base_portal_cast", 1.0),
            // (29 Nov 2026, a fix) the base's bed is a bed for the night: the block tracker reads the loaded chunks round the feet
            // for the beds it tracks at every scan, not only baritone's chunk cache (BaseBed, BlockTracker): at dusk the night's
            // build said "no bed known" with the base's bed 15 blocks off, placed after its chunk had loaded
            java.util.Map.entry("base_bed_known", 1.0),
            // (28 Dec 2026, a fix) the base's furnaces and crafting tables are known to the block tracker, though the guard lets
            // nobody break them: before, the buddy put its own beside them and smelted in one (BaseStations, BlockTracker)
            java.util.Map.entry("base_stations_known", 1.0),
            // (29 Nov 2026, a fix) the click that opens a container aims at a point of its faces the game's own crosshair meets
            // clear of every entity in front of it (an item frame, a painting, an armour stand, a mob), and waits while that
            // crosshair is on an entity; the base's walk takes a stand only with such a point in reach (ClearClick, ClearAim,
            // ContainerStand): item frames on the chests' faces took the clicks, the chests never opened, and the stocking pass
            // passed over 36 of 53 chests
            java.util.Map.entry("container_click_clear", 1.0),
            // (29 Nov 2026, a fix) a resource task takes nothing from a container the tracker bans as out of reach or whose open
            // was given up twice in ten game minutes; the item is crafted or mined instead (ContainerSkip, ResourceTask): a
            // furnace in a chest out of reach was walked back to 21 times, during its ban too, never crafted from the cobblestone
            java.util.Map.entry("container_given_up_skip", 1.0),
            // (15 Dec 2026, off: a candidate, the mismatch logged always) an open menu is the target container's only when the click
            // went to it; another's is shut, its aim not used again for the target, and the open counts as given up: a fetch from a
            // chest with item frames sat 60 s at a time for 5 minutes, read as the chest below opened; unproven, the round's branch
            // had a filter fault of its own (AbstractDoToStorageContainerTask, ClearAim.openedAnother)
            java.util.Map.entry("container_menu_match", 0.0),
            // (15 Dec 2026; on since 16 Dec, a fault fix: smoke realfort-grond-proef 8 of 8 home, nothing of the base broken) the base's grounds: during an order a column of 64
            // round the bed where only ground, small plants and a tree's leaves on a way are broken, never a player's blocks;
            // wool blocks no order source anywhere, leaves no target round the base (BaseGuard.groundsBreak, refusesTarget)
            java.util.Map.entry("base_grounds", 1.0),
            // (16 Dec 2026, a fault fix, on) the base's item frames and paintings, their cells and their walls, kept whatever the
            // guard gives way (BaseGuard.hungCell): a table put down in the storage room knocked two frames off (grond r7)
            java.util.Map.entry("base_hung_keep", 1.0),
            // (16 Dec 2026, a fault fix, on) a double chest is opened by the half a stand sees, not always by the memory's left
            // half: the back half of a storage room's pairs had no stand in the room (ContainerStand.seenHalf)
            java.util.Map.entry("pair_open_seen", 1.0),
            // (16 Dec 2026, a fault fix, on) the store at the base and the walk home take the station the order's last craft or
            // smelt put down back in the bag first (StationsBack.orderEndOn, KeepGoodsTask): a tnt order's table stayed (grond r4)
            java.util.Map.entry("order_end_stations", 1.0),
            // (16 Dec 2026, a fault fix, on) a drink for a burn holds through a gap of up to a second in the on-fire flag
            // (FireDrink.burnLately): in a fire block the flag drops between hits and cut 585 drinks in one run (wrat1 r24)
            java.util.Map.entry("fire_drink_gap", 1.0),
            // (16 Dec 2026, a fault fix, on) a run's planned next path is checked from where the buddy joins it, and once more
            // right before an early splice (RunKeepAhead.spliceOn): t2f r116 spliced back through its chasers
            java.util.Map.entry("run_next_splice", 1.0),
            // (16 Dec 2026, a fault fix, on) a double chest is skipped only when both halves are, and the click goes to the other
            // half once one is given up on (ContainerSkip.pairOtherOn): a stand in a sealed pocket kept the unreachable half
            java.util.Map.entry("pair_give_up_other", 1.0),
            // (16 Dec 2026, a fault fix, on; the critic's change) a run turns on a cube in contact only when that cube landed a
            // counted hit (CombatCommit.hitPick): t2f r93 turned on a cube that never hit while its wither skeletons closed in
            java.util.Map.entry("hit_pick_cube_hitter", 1.0),
            // (16 Dec 2026, a fault fix, on) the walk home takes back the blocks the buddy put into air in the base's box during
            // the order (OwnPlacesBack, KeepGoodsTask): cobblestone stayed in a player's base (grond2 r1 and r7, kist2 r7)
            java.util.Map.entry("order_end_places", 1.0),
            // (16 Dec 2026, a fault fix, on) a container's clear point counts only when the look as it settles (the pitch nudge)
            // still meets it, and a kept point whose ray stays off is left out (ClearAim): three chests skipped every pack
            java.util.Map.entry("clear_aim_settled", 1.0),
            // (16 Dec 2026, a fault fix, on) a diagonal into a closed door is refused: the door check had y for z
            // (MovementDiagonal.cost): walks out of a house stood at the front door
            java.util.Map.entry("diagonal_door_z", 1.0),
            // (16 Dec 2026, a fault fix, on) a bow draw that has not begun 2 s after the use key went down is told with what may
            // take the click, and the creeper hunt sets that creeper aside (ForcedBowTask): a hunt stood 11.5 minutes drawing
            java.util.Map.entry("bow_draw_stall", 1.0),
            // (16 Dec 2026, a fault fix, on) another item in use when the bow would draw (the shield a fight raised): the key up for
            // a tick so the game lets it go (ForcedBowTask): the cause of that 11.5-minute stand
            java.util.Map.entry("bow_draw_other_use", 1.0),
            // (24 Dec 2026, a fault fix, on) the stalled draw's clock runs only while the bow does (ForcedBowTask): a press cut off
            // earlier set the creeper engaged next aside in the same second
            java.util.Map.entry("bow_stall_fresh", 1.0),
            // (24 Dec 2026, a fault fix, on) the creeper hunt's walk away from a creeper within 5 is no walk past it
            // (CreeperBowHunt.pathNear): one hunt stood six minutes by a creeper behind rock
            java.util.Map.entry("creeper_way_out", 1.0),
            // (16 Dec 2026, a fault fix, on) the knock steer looks for a knock's motion four ticks after a hurt, not two: an
            // arrow's knock came on the third and nothing steered (KnockSteer)
            java.util.Map.entry("knock_arm_late", 1.0),
            // (16 Dec 2026, a fault fix, on) no knock steer while the body is crouched on the ground and not lifted: the sneak
            // holds it on the edge, and the steer's release of the sneak slid it off a 1x1 top into the lava (KnockSteer)
            java.util.Map.entry("knock_steer_lifted", 1.0),
            // (19 Dec 2026, a fault fix, on) the steer's forecast as the game moves the body (down first, sideways after), the
            // sprint with a forward key, and the stand as the block that carries the body (KnockSteer)
            java.util.Map.entry("knock_steer_exact", 1.0),
            // (19 Dec 2026, a fault fix, on) while the steer has the body nothing is eaten, drunk or drawn and no path takes the
            // keys: a bite leaves a fifth of the push and no sprint (KnockSteer, FoodChain)
            java.util.Map.entry("knock_steer_free", 1.0),
            // (20 Dec 2026, a fault fix) a knock that leaves the body standing with its middle over a drop and no path steering: the
            // edge settle walks it back onto its block, as after a path's let go (KnockSteer.settleDue, EdgeSettle)
            java.util.Map.entry("knock_settle", 1.0),
            // (22 Dec 2026, a fix) with the shield up before a lit creeper a knock off a stand is not steered: the steer lowers the
            // shield, and a short fall costs less than the blast (KnockSteer.shieldFirst)
            java.util.Map.entry("knock_creeper_shield", 1.0),
            // (22 Dec 2026, a fix) where a warden was seen no mob under the ground is hunted for the rest of the order, and a
            // search there climbs out first (WardenSpot)
            java.util.Map.entry(WardenSpot.SWITCH, 1.0),
            // (28 Dec 2026, a fix) the walk home does not go back along its own trail to a warden seen in the last five minutes, and
            // the path finder prices the ground round it (WardenSpot)
            java.util.Map.entry(WardenSpot.TRAIL_SWITCH, 1.0),
            // (29 Dec 2026, a fix) nor is a mob hunted whose way leads by there (WardenSpot.refusesWay)
            java.util.Map.entry(WardenSpot.WAY_SWITCH, 1.0),
            // (31 Dec 2026, off: 3 dead in 8 runs, with wardens left by earlier runs about) no ore within 24 of a warden seen in the last five minutes and the mine walks off it first, and no pillar
            // with an angry one about (CombatCommit.wardenNoPerch)
            java.util.Map.entry(WardenSpot.ORE_SWITCH, 0.0),
            java.util.Map.entry(WardenSpot.PERCH_SWITCH, 0.0),
            // (31 Dec 2026, off till its own smoke) the legs of a run end 32 across from a roused warden
            java.util.Map.entry(WardenSpot.FAR_SWITCH, 0.0),
            java.util.Map.entry(WardenSpot.PATH_SWITCH, 1.0),
            // (28 Dec 2026, a fix) and wider round one that was after the buddy of late (WardenSpot.pathRadius)
            java.util.Map.entry(WardenSpot.WIDE_SWITCH, 1.0),
            java.util.Map.entry(WardenSpot.INNER_SWITCH, 1.0),
            // (28 Dec 2026, a fix) a lesser mob in the way of a run from an angry warden gets two blows, no more (CombatCommit.wardenEndsFight)
            java.util.Map.entry(WardenSpot.RUN_ON_SWITCH, 1.0),
            // (28 Dec 2026, a fix) a run from a warden begins and ends by its anger (CombatCommit.wardenFacts)
            java.util.Map.entry(WardenSpot.ANGER_SWITCH, 1.0),
            // (28 Dec 2026, off) such a run ends out of the boom's reach, down or up as well as across (WardenSpot.boomShort): two of seven runs
            // with it died, the buddy stood still 22 under an angry warden that came down after it
            java.util.Map.entry(WardenSpot.BOOM_SWITCH, 0.0),
            // (28 Dec 2026, a fix) and digging down in such a run is no stuck run (CombatCommit.wardenDig)
            java.util.Map.entry(WardenSpot.DIG_SWITCH, 1.0),
            // (22 Dec 2026, a fix) a walk home stalled beside the base with the sea over the cave goes to the nearest land first and
            // home from there (HomeShore)
            java.util.Map.entry(HomeShore.SWITCH, 1.0),
            // that land has no air or sea under it (HomeShore.dry), and an iceberg's buried ice may be dug in the base's grounds
            // (BaseGuard.layer): two bases in a frozen ocean, three walks home of 30 minutes and more, one order lost (25 Dec 2026)
            java.util.Map.entry("home_shore_solid", 1.0),
            // (26 Dec 2026, a fix) before those legs the walk home goes back up the way the buddy came down, once: it was open and dry
            // while the buddy sat under the base's floor on an iceberg for half an hour (realfort-ijszee-proef r3), HomeWalkTask; and
            // that floor is no land either (HomeShore.dry)
            java.util.Map.entry("home_trail_back", 1.0),
            // (28 Dec 2026, a fault fix) that way back up on dry land too, once the climb beside the base stalled twice at one place
            // (HomeShore.dryAgain)
            java.util.Map.entry(HomeShore.DRY_SWITCH, 1.0),
            // (27 Dec 2026) the foot of the own shaft is no open ground, so that way goes on up to the surface (DownTrail.inHole)
            java.util.Map.entry("trail_shaft", 1.0),
            // (27 Dec 2026) from a mine to a base that stands in the sea: up the own way down first, then over the water (HomeWalkTask,
            // HomeShore.inSea)
            java.util.Map.entry("home_trail_first", 1.0),
            // (30 Dec 2026) that way refused for a warden is asked for again later, it was not tried (HomeShore.askAgain)
            java.util.Map.entry("home_trail_again", 1.0),
            // (31 Dec 2026, a fault fix) the walk home stalled afloat beside a base high over the sea goes to the shoal nearest the bed, else to the land nearest the bed
            // and up from there (HomeShore.afloat, HomeWalkTask.shore): 13 minutes of swimming back to the water under its edge
            java.util.Map.entry("home_shore_afloat", 1.0),
            java.util.Map.entry("home_shore_ground", 1.0),
            // (27 Dec 2026, a fix) the sea over the way home counts under its ice too (HomeShore.underIce)
            java.util.Map.entry("home_shore_ice", 1.0),
            // (27 Dec 2026, a fix) the netherrack dig ends once the bag can take no more of it (NetherRestock.update)
            java.util.Map.entry("restock_bag_full", 1.0),
            // (27 Dec 2026, a fix) the block check before the sea waits for a path to the camp, not one to another goal (CampRefillStep.gate)
            java.util.Map.entry("camp_gate_other_goal", 1.0),
            java.util.Map.entry("grounds_buried_ice", 1.0),
            // (22 Dec 2026, a fix) the search of that walk, cut off by its 2 s with ways left to try, gets one of 10 s from the same
            // block (LongSearch)
            java.util.Map.entry("home_climb_long", 1.0),
            // (16 Dec 2026, a fault fix, on) a bed the night could not get to is banned for 5 minutes, so the next try takes
            // another: the same out-of-reach bed in a large base took two tries of 45 s (NightSleepTask.walk)
            java.util.Map.entry("night_bed_unreachable", 1.0),
            // (16 Dec 2026, a fault fix, on) a step out of fire or a punch hold begun in another level, by a body since dead, or
            // under a game clock that has gone back is dropped (WorldSurvivalChain.fireStep): a death by fire in the nether left
            // the next run walking 9.6 minutes through the overworld toward the nether's cell, and the base was out of reach
            java.util.Map.entry("fire_step_reset", 1.0),
            // (16 Dec 2026, a fault fix, on) nether wart with none in view: the wander is the blaze rods' fortress search, not a
            // walk in one direction (MineAndCollectTask): two wart orders wandered 40 minutes and never came to a garden
            java.util.Map.entry("wart_fortress_search", 1.0),
            // (16 Dec 2026, a fault fix, on) a Silk Touch tool only when no other tool in the bag (not a sword) is right for the
            // block (ToolPick.silkOff): the wear chain read no enchantment, and an ore order's ore would come home as its block
            java.util.Map.entry("tool_silk_last", 1.0),
            // (28 Dec 2026, a fault fix) shears and Silk Touch are no tool for leaves while an order wants an apple or a sapling (ToolPick)
            java.util.Map.entry("leaf_loot_hand", 1.0),
            // (16 Dec 2026, a fault fix, on; read by the buddy's order) at night within the base's radius (48) of its bed the
            // night is the bed's, no hole (Obtain.holeNight; 16 before): in a large base the hole held the buddy still until
            // the morning after the bed refused its first try at dusk, 10 and 6 minutes of two orders
            java.util.Map.entry("base_night_reach", 1.0),
            // (2 Jan 2027, on; read by the buddy's order) the night's hole begins with the phantoms' dark, not before sunset, when only
            // the phantoms ask for it: a bed standing near gets its turn first (Obtain.holeWaits)
            java.util.Map.entry("night_hole_late", 1.0),
            // (29 Nov 2026, a fix) during an order from a base the cells in which the buddy broke or put a block are free of
            // base_no_break (BaseGuard.own): the night's shelter dug and walled by the base left every way out guarded,
            // the pillar up as well, and two runs stayed shut in for 25 and 45 minutes
            java.util.Map.entry("base_own_cells", 1.0),
            // (29 Nov 2026, a fix) base_no_break never leaves the buddy without a way out: shut in in the base's box (ten seconds
            // within two blocks of one spot with three searches that searched every cell they could reach) or hit by lava or fire
            // there, blocks may go into lava, fire and air in the box; thirty seconds on and still shut in, natural blocks (stone,
            // dirt, deepslate, netherrack, ores) may be broken too, never a container, bed, station, door, glass or building block;
            // it holds again ten seconds after the buddy left the spot (BaseGuard.GiveWay): the base's lava farm burnt open and
            // its lava ran over the storage room's floor, and the buddy stood 18 minutes among the chests with no way out
            java.util.Map.entry("base_guard_give_way", 1.0),
            // (29 Nov 2026, a fix, his rule 55) ten seconds over the lava sea with three searches finding no way on, whichever
            // task asked: the survival chain walks the buddy back to firm ground (or back along the way it came) over that task
            // (SeaStuck, RimRetreat): the camp's walk and the fortress search shuttled four minutes on the tip of the buddy's own
            // bridge over the deltas' sea until a ghast's ball put it into the lava
            java.util.Map.entry("sea_stuck_retreat", 1.0),
            // (28 Dec 2026, a fault fix) in the water of a hole in sea ice with no way on: one block of the rim broken, and out (IceHole)
            java.util.Map.entry(IceHole.SWITCH, 1.0),
            // (29 Nov 2026, a fix, his rule 55) under fire resistance the lava escape's exit is no shore within 3 of a magma cube
            // nor in a dead-end pocket (no dry way on 6 blocks off), for half a minute an escape, and may swim back through the
            // lava to a clear one; a size-1 magma cube in a blow's reach gets the fight's blow during the escape, and is no part
            // of a crowd to run from (LavaShoreClear, EscapeFromLavaTask, CombatCommit.crowded): a pocket with cubes on it put the
            // buddy back into the lava from every cell, and four size-1 cubes killed it swimming with the potion on
            java.util.Map.entry("lava_exit_clear", 1.0),
            // (29 Nov 2026, a fix, his rule 55) an order of magma cream with no fire resistance on or in the bag looks for cubes
            // in the fortress's chunks, not the basalt deltas'; and with a ghast's line the edge settle walks on inland up to 2
            // blocks past the edge it hung off (CollectMagmaCreamTask.deltasBare, EdgeSettle.inland): two bare cream hunts died
            // off the deltas' rims, one standing on the edge it had settled onto when the ghast's next ball came
            java.util.Map.entry("cream_no_deltas_bare", 1.0),
            // (29 Nov 2026, a fix, rule 55) a magma cube of size 1 or 2 about to hit, in the aura's reach with a line, gets the aura's
            // blow in a fight, a run or under the flee line (a second at most, then two of the run), and the lava escape under fire
            // resistance gives way to it as to the fight's blow at a size-1 cube (CubeReach, MobDefenseChain.smallCubeBlow,
            // WorldSurvivalChain.tinyCubeBlow): size-2 cubes hit the swimming buddy from behind for 32 s of the escape
            java.util.Map.entry("small_cube_blow", 1.0),
            // (29 Nov 2026, a fix, rule 55) a walk back from a rim whose searches find no path steps to the nearest firm cell within
            // 4 (no hit from it ends in lava or a fall), and with none puts blocks in on the drop side, leaning out as a player
            // bridges where the one face is the stand block's side (RimRetreat, RimFirm, RimGuardTask): the sea-stuck walk back had
            // no path six times and the buddy stood on a single cobblestone block over the deltas' sea till a cube's hit
            java.util.Map.entry("rim_retreat_firm", 1.0),
            // (4 Dec 2026, a fix) the rim guard of rim_retreat_firm takes the cell over the block that carries the body, not
            // the feet's cell, when the centre hangs over air on an edge (RimRetreat.standOn): the guard of the air cell
            // walked the body off the last sliver of a bridge stub, 30 blocks down. Off: the feet's cell, as before
            java.util.Map.entry("rim_stand_support", 1.0),
            // (4 Dec 2026, a fix) a nether bricks smelt begun in the overworld holds however far its fuel trip goes, and the
            // base's furnaces count for the netherrack out to 32 blocks of the bed (BricksHome.hold): the step flipped between
            // the smelt and the walk to the bed at 24 and 32 blocks, 94 times till the stall clock; and with the first load's fuel
            // in the bag (none in the base's chests) the loads start at once, no coal trip first (HomeSmeltTask.fuelFirst). Off: as before
            java.util.Map.entry("bricks_smelt_hold", 1.0),
            // (29 Nov 2026, a fix, rule 55) a stalled magma cube is no stalled cube within 3 beside a rim stand and under it by no
            // more than its jump brings its top over the feet (size 1 2.4, size 2 3.6, at most 4; MobReachability, CubeReach): a
            // size-2 cube three below was ignored as stalled, jumped, and knocked the buddy into the lava
            java.util.Map.entry("cube_stalled_rim", 1.0),
            java.util.Map.entry("route_trade_hoglin_buddy", 0.0),
            // (11 Nov 2026, a fix: the pillbox the route's brew was made in stayed the fight's camp and corner under the brewed
            // potion, as the brewed one followed the traded one with no gap; once the brew is through and the potion on, the camp
            // is picked again as the fire-proof one, at the box's open side; CollectBlazeRodsTask, E1111-1500.1)
            java.util.Map.entry("brew_camp_repick", 1.0),
            // (11 Nov 2026, a fix: once the batch's potions are out of the stand the brew is done; the bag's spare water bottle
            // started a second batch and the brew was given up for no cream with its potions in the bag, BrewFireResistanceTask)
            java.util.Map.entry("brew_once", 1.0),
            // (confirmed 12 Nov 2026, realfort-doorlopen-mc1 at look 3: phase 3 passed with the wart 57 against 70 of 90 pairs,
            // z 2.41, fewer deaths a blaze: in phase 3 no walk-away from a blaze's sight, BlazeFight)
            java.util.Map.entry("route_errand_noaway", 1.0),
            // (12 Nov 2026, a fix of the slime ball's fetch, his "test it" of steering 168: with no slime in sight in the
            // overworld, a branch mine at y 8 instead of a walk over the ground; slimes live below y 40, KillAndLootTask)
            java.util.Map.entry("slime_dig", 1.0),
            // (12 Nov 2026, a fix: the route brews one batch; past it no brew box is planned again, CollectBlazeRodsTask)
            java.util.Map.entry("route_brew_one", 1.0),
            // (12 Nov 2026, a fix: at a camp spot only a fire within a block of its radius is put out, CollectBlazeRodsTask)
            java.util.Map.entry("fire_at_spot", 1.0),
            java.util.Map.entry("fire_walk_once", 1.0),
            // (12 Nov 2026, a fix, look 62: no box by the spawner that needs more blocks than the bag holds, CollectBlazeRodsTask)
            java.util.Map.entry("pillbox_bag_check", 1.0),
            // (12 Nov 2026, a fix of M3.3: raw gold smelted in batches of 16, not all at the end, CollectGoldIngotTask)
            java.util.Map.entry("gold_batch", 1.0),
            // (12 Nov 2026, a fix, look 63: under the lava the kept potion goes down at once, RouteRules.wayLetGo)
            java.util.Map.entry("route_hold_under", 1.0),
            // (26 Nov 2026, a fix, heel-255-mc3 r19: a drink begun in the lava is finished while the buddy still burns,
            // RouteRules.wayKeepBurning)
            java.util.Map.entry("route_hold_burn_on", 1.0),
            // (26 Nov 2026, a fix: the route's errand ends 15 minutes after phase 3 began with the spawner known, the far
            // pass included, not by a stall; RouteRules.errandCapped)
            java.util.Map.entry("route_errand_cap_s", 900.0),
            // (12 Nov 2026, steering 170: far cave gold with 15 armour only at y 0 or above and not beside lava, MineAndCollectTask)
            java.util.Map.entry("gold_cave_safe", 1.0),
            // (12 Nov 2026, a fix: with a calm neutral by the target and no axe, the pickaxe, which never sweeps, WeaponPick)
            java.util.Map.entry("neutral_pick", 1.0),
            // (12 Nov 2026, a fix: under fire resistance no shield for a blaze's small fireball, MobDefenseChain)
            java.util.Map.entry("fr_no_fireball_shield", 1.0),
            // (12 Nov 2026, a fix meant on since 6ac7c955 but left out of this list, so off: under fire resistance a hiding place
            // from before the potion is left; one kept leashed the fight to its pocket through a whole traded potion, 75 blazes
            // let go and no kill, route-51 on box 2)
            java.util.Map.entry("fr_hide_drop", 1.0),
            // (12 Nov 2026, his yes to steering 170's plan: the gold mine at feet -17, the sculk walk-away doubling capped at 96
            // blocks, BranchMineTask)
            java.util.Map.entry("gold_mine_y", -17.0),
            java.util.Map.entry("sculk_away_cap", 1.0),
            java.util.Map.entry("route_hold", 1.0),
            java.util.Map.entry("route_hold_fight", 1.0),
            // (route jar 3: on the way, before the spawner fight, the potion goes down only in lava for 2 s or at 12 hp, or
            // burning at 10 hp, RouteRules.wayLetGo)
            java.util.Map.entry("route_hold_way", 1.0),
            java.util.Map.entry("route_rods2_camp", 1.0),
            java.util.Map.entry("route_trade", 1.0),
            // (route jar 4, 9 Nov 2026: a piglin is passed over only while a hoglin is within 12 of it or of the buddy, 0 the
            // old 64 from the piglin; the trade's dead end counts only time with no piglin known, 0 the old clock of no ingot
            // taken, FireResTradeRules.decideRoute)
            java.util.Map.entry("route_trade_hoglin", 12.0),
            java.util.Map.entry("route_trade_known", 1.0),
            java.util.Map.entry("run_bite_wither", 14.0),
            java.util.Map.entry("run_shelter_wither", 1.0),
            java.util.Map.entry("run_no_douse", 1.0),
            java.util.Map.entry("run_turn_fight", 1.0),
            // (2 Dec 2026, a fix) a run in the nether with a melee chaser within 12 (out of its sight only closer than 8): the
            // run's goal measures the crowd's distance flat, so it stays ahead of them on the ground, and its search prices a
            // dig, a pillar, a drop of 3 or more and a cell within 3 of a chaser at twenty blocks of walking each (RunKeepAhead).
            // Four deaths to wither skeletons: at the run's 24 blocks the path dug down, pillared, dropped or doubled back past
            // them and a gap of 9 to 10 was 2 within 2.5 s. Off: the run's goal and search as before
            java.util.Map.entry("run_keep_ahead", 1.0),
            // run_melee_hp (off, 25 Dec 2026, row E1224-2236.1): a committed run in the nether with a melee chaser close pays for the blows
            // the search forecasts itself (RiskField, the melee mobs alone), which it printed and did not charge. run_keep_ahead prices
            // the cells round a chaser as it stands when the search begins; one 4 off walked onto the way meanwhile (dag13anker
            // r3). over 136 runs from two wither skeletons or more those with a forecast of 10 hp or more (42) lost 8.3 hp in 12 s,
            // the others 3.2 (tools/runhp.py). the value is the weight
            java.util.Map.entry("run_melee_hp", 0.0),
            // (27 Dec 2026, a fix, on) a run from an angry pack of zombified piglins does not lead back past it (RunKeepAhead.withPack)
            java.util.Map.entry("run_pack_no_back", 1.0),
            java.util.Map.entry("spawner_wait_cap", 90.0),
            // (fixes of 18 Nov 2026, three live looks at the newest build: stalls of 11 to 40 minutes at full health)
            // the fill where the buddy stands only in a source: in a cave stream the click every 3 s filled nothing and cut the
            // dig of the lid over the source below, CollectBucketLiquidTask (look 121)
            java.util.Map.entry("bucket_in_source_only", 1.0),
            // in water the sky is read over the top of the water column, not over the head: in a 1x1 pit "under a roof" and
            // "open water" took turns every second, BranchMineTask.overWater (look 120)
            java.util.Map.entry("water_roof_column", 1.0),
            // the obsidian cast's frame and pour read only from loaded chunks, else the walk to its stand: from an unloaded
            // chunk the frame read air, and build and walk took turns on a chunk line, PlaceObsidianBucketTask (look 122)
            java.util.Map.entry("cast_chunk_wait", 1.0),
            // the branch mine's way down through the open, once "nothing under any step" chose it, is kept till it ends, the
            // feet are two lower or 30 s have passed: on a rim it and the staircase took turns every second for minutes,
            // BranchMineTask (looks 117, 119)
            java.util.Map.entry("down_way_keep", 1.0),
            // a take-along of blocks that ends "done" with nothing got bans what is left, as a timeout does: a cluster seen
            // through water began again every 7 s with no pickup, TakeAlongChain (look 115)
            java.util.Map.entry("take_along_done_ban", 1.0),
            // a take-along of logs counts and takes only the woods the order's bill names: with oak in the bag an acacia
            // order's take-along began on every oak cluster and ended done at once, 117 restarts in a run (18 Dec 2026,
            // realfort-oppervlak4-proef r3), TakeAlongChain
            java.util.Map.entry("take_along_wood", 1.0),
            // a take-along that ends blocked (in water, lava or fire, or no tool) bans what is left too: one began dry, went into water
            // on its way to a flint, ended, and began again after every cooldown, 264 times in 28 minutes, TakeAlongChain (look 194)
            java.util.Map.entry("take_along_blocked_ban", 1.0),
            // the creeper step outside a run holds until the fuse has no charge and the creeper is past 7, as inside a run: it let go at
            // unlit and over 5 with the fuse charged, and a pickup walked back in to the blast, CreeperStep (21 Nov 2026)
            java.util.Map.entry("creeper_hold_drain", 1.0),
            // no break over sand or gravel that rests on lava: the gravel falls into the lava and the buddy after it, LavaBreak
            // (21 Nov 2026, heel-140-mc2 r1)
            java.util.Map.entry("dig_lava_loose", 1.0),
            // (read by the buddy, ObtainSafe.Shelter.logsEnd) a night shelter's logs step that brought nothing keeps the shelter's tries
            // counted: "no log in reach" after 0 s set them back, and an empty bag waited open for ten minutes (21 Nov 2026, look 195)
            java.util.Map.entry("shelter_logs_keep_tries", 1.0),
            // the gold step's stone pickaxe counts every stone a stone pickaxe takes, not cobblestone alone, TradeGold (21 Nov 2026)
            java.util.Map.entry("gold_stone_any", 1.0),
            // the gold step's stone pickaxe craft under way counts as covered by the bag: its own table, set down, was out of the
            // bag, the step ended "the pickaxes kept" mid-craft with stone and sticks left, TradeGold (heel-152-mc2 r1)
            java.util.Map.entry("gold_stone_making", 1.0),
            // the same for the rods task's stone pickaxe with none usable left (nether_pick_make): the craft under way is not cut
            // for the bag's table set down, CollectBlazeRodsTask (look 203)
            java.util.Map.entry("nether_pick_making", 1.0),
            // the brew errand's ring walk on a rim with no way on for a second walks back to firm ground first and gives the point
            // up, as the wander does (RimRetreat, his 55): a blaze's fireball knocked the buddy off a bridge's bend, CollectBlazeRodsTask (look 204)
            java.util.Map.entry("errand_rim_retreat", 1.0),
            // the brew errand's ring point Baritone finds no path to three times is given up at once, not after 20 s: in the deltas
            // every point lay across open air, eight minutes standing, CollectBlazeRodsTask (box 3 heel-160-mc3 r3)
            java.util.Map.entry("errand_nopath_skip", 1.0),
            // canReach's ocean rule leaves a block under the sea out only while the feet are at or above that water's top: in a cave
            // under sea level the walk crossed the rule's y line and the block flipped out and in for 43 minutes, WorldHelper (look 205)
            java.util.Map.entry("ocean_rule_top", 1.0),
            // a thing a closest task lets go while it is still there (a block not air, a mob or a drop alive) the eighth time in
            // three minutes is banned for five: a block under the sea flipped out and in 260 times in 43 minutes, and looks 130,
            // 151 and 202 were the same loop with other triggers, AbstractDoToClosestObjectTask (look 205)
            java.util.Map.entry("flip_guard", 1.0),
            // (read by the buddy, Alto) the slime ball's one search keeps its forty minutes through a branch mine's give-up of its
            // depth: the mine walks on and begins afresh; a give-up near the surface ended 13 of 68 searches within five minutes
            // (21 Nov 2026, the evaluation of 21:05)
            java.util.Map.entry("slime_search_whole", 1.0),
            // (read by the buddy, Alto and ObtainRoute) the slime search's forty minutes count over its tries of one order: a
            // try stopped from outside (food, a shield, the night's hole) banks its time and the next goes on from there. each
            // stop began the forty minutes again: 69 of 179 searches given up ran past 41 minutes, up to 84, and two runs stalled
            // in the search at the rig's 45 minutes without progress (the read heel-slime-search, 26 Nov 2026)
            java.util.Map.entry("slime_clock_fix", 1.0),
            // (on since 27 Nov 2026: test nacht confirmed, 90 pairs, the portal phase into the nether alive A 78 B 88, deaths A 12 B 2;
            // read by the buddy, Obtain and ObtainSafe) the night's rules on the route's last stretch
            // (M3.3b and M3.4 in the overworld, no bed tonight) whatever the armour: the night's hole holds on the surface, and a
            // surface piece of M3.4 (food, bed, tables, bottles, the walk to the portal) waits shut in for the morning. every
            // night rule ends at armour 15, which the kit with golden boots counts: 14 of 24 deaths between M3.3 and the nether
            // came on the surface at night, 8 of them after the slime search gave up (the read heel-slime-search, 26 Nov 2026)
            java.util.Map.entry("night_route_m34", 1.0),
            // the branch mine's own tunnel with the feet two or more above its height steps a stair down, checked at the stair's
            // height: the level step lay up to eight under the feet over a cave's open space, three minutes of searches that got
            // two blocks, BranchMineTask (look 208)
            java.util.Map.entry("tunnel_stair_down", 1.0),
            // the take-along's miner searches the world round the feet as far as the sight when the tracker's short list holds
            // none of the detour's blocks: it wandered off and the detour ended with nothing got, TakeAlongChain (look 209)
            java.util.Map.entry("take_along_local", 1.0),
            // a flat or falling diagonal that edges round a blocked corner needs a floor under the open corner, at the feet's
            // floor or one lower: to clear the blocked column the 0.6 wide box stands for a tick wholly in the open one, and
            // with no floor there it drops through. two falls from a nether rim to the lava, mining gold (22 Nov 2026, the
            // evaluation of 03:05: heel-178-mc1 r2, heel-173-mc3 r3), MovementDiagonal
            java.util.Map.entry("diag_edge_floor", 1.0),
            // (19 Dec 2026) a path's step or drop down onto farmland costs this many ticks more, about a dozen blocks of walking: it
            // tramples the crop half of the times or more. two of eight orders from the copy of a real base trampled the same wheat
            // on the way out (realfort-eigen-proef r1, r8), CalculationContext.trample
            java.util.Map.entry("trample_cost", 60.0),
            // (19 Dec 2026) digging while it hangs on a vine or a ladder the buddy keeps sneak down, or it slides out of reach before
            // the block breaks and climbs back for ever (realfort-basis r85.A: four minutes, 258 times), DestroyBlockTask.clings
            java.util.Map.entry("vine_cling", 1.0),
            // (26 Dec 2026) dry, a block in reach is dug from the vine or ladder the buddy hangs on after this many ticks there:
            // with no floor in reach of the log it climbed and slid under a jungle tree for four minutes (realfort-gifvlucht-proef
            // r12), DestroyBlockTask.hungLongEnough; 0 is off
            java.util.Map.entry("vine_dry_wait", 40.0),
            // (26 Dec 2026) climbing a vine or a ladder the look stays where it is near the middle of the column and the feet
            // strafe: aiming at the middle from beside it turned the look half round in one tick, nine anti-cheat flags in the
            // same run, MovementPillar.climbSteer
            java.util.Map.entry("climb_still_look", 1.0),
            // (19 Dec 2026) the ghast shelter's rest of 10 s after ground it gave up holds for the ground within 3 blocks too, not for
            // that one cell alone: the two were taken in turn every tick (realfort-dag1222-proef r3), GhastShelterChain.restRefuses
            java.util.Map.entry("ghast_rest_near", 1.0),
            // (19 Dec 2026) a foe in the buddy's own hole, walls on all four sides, is hit whether it has hit the buddy or not, and a
            // witch in there is not outside the walls (CombatBrain.noteCellMobs)
            java.util.Map.entry("cell_mob_swing", 1.0),
            // (19 Dec 2026) a new effect is a witch's throw with another effect on already (FoeRules.effectGained)
            java.util.Map.entry("witch_blame_each", 1.0),
            // (19 Dec 2026) a drink under way is no bite under way for the meal's rules in a run or a fight (FoodChain.isBiting)
            java.util.Map.entry("drink_no_bite", 1.0),
            // the gold step's "at the fortress" (within 32 of the spawner) once seen holds for the step: on a rim 31.4 and 32.3
            // off, the step flipped every second between its fold and handing the tick to the pillbox walk, 4.3 minutes, TradeGold
            // (look 211, 22 Nov 2026)
            java.util.Map.entry("gold_fortress_latch", 1.0),
            // the portal's wait holds while the body is in the portal at all (the flag, the feet's cell or the one above), with a
            // step into the cell beside the feet: bobbing in water by the bottom cell, the wait and the walk back in (whose first
            // step leaves a portal) took turns every second, 874 times in 40 minutes, EnterNetherPortalTask (look 212)
            java.util.Map.entry("portal_wait_touch", 1.0),
            // the gold step's piglin guard (gold ore on Baritone's global never-break list) is one state for every step: a step
            // replaced the tick it guarded left gold ore on the list for the run, 4 rounds and 40 minutes with no ore broken,
            // TradeGold (look 213, heel-183 r4)
            java.util.Map.entry("gold_guard_shared", 1.0),
            // an ore the gold step left for a piglin by it is not taken again for 90 s: out of sight the piglin seemed gone and
            // the same far ores were walked to in turn, TradeGold (look 216, heel-188-mc2 r1)
            java.util.Map.entry("gold_piglin_hold", 1.0),
            // the gold search's ring points: a floor counts under the way only within 16 (and 6) blocks, the sea's level the
            // lowest; ground 29 under a bridge was a floor (look 217, heel-190-mc3 r3), TradeGold, TradeGoldRules.SEARCH_FALL
            java.util.Map.entry("gold_search_fall", 1.0),
            // a plant with no collision in the ray to the block to break (short grass in the feet's cell) is cut first, as a vine
            // is: a swamp start's stone pit dug nothing (look 219), DestroyBlockTask.clearableInTheWay
            java.util.Map.entry("clear_plants", 1.0),
            // the stone pit's dry walks pass over a stand beside a pit already tried (it would be refused there), MineAndCollectTask
            // (look 219)
            java.util.Map.entry("dry_walk_pit_free", 1.0),
            // Baritone's mob avoidance: a slime of the smallest size is not avoided, and a crowd's stacked factor stops at 1024: 19
            // tiny slimes priced every block past COST_INF and the buddy stood 23 minutes (look 222), Avoidance
            java.util.Map.entry("avoid_crowd_cap", 1.0),
            // the buddy's night shelter walks to flat ground also once its three hand digs are spent, twice at most: it waited 11
            // minutes in the open with 9 blocks (look 220), ObtainSafe
            java.util.Map.entry("shelter_flat_after_hand", 1.0),
            // the escape under a lid when drowning: no bite while low on air in water, the jump let go for the lid break with
            // the floor under the feet (afloat a block breaks five times slower), and the walk to air's stuck clock waits up to
            // 2 s for the first path; the buddy drowned under one diorite (look 223, heel-202-mc3 r4), WorldSurvivalChain
            java.util.Map.entry("drown_lid", 1.0),
            // the block being broken under water when the drown escape begins, and its kind within two, are out of the picks
            // two minutes: the task walked back into the same flooded cells for the same copper and the second escape failed
            // (look 223), WorldSurvivalChain.drownedAtBan
            java.util.Map.entry("drown_ore_ban", 1.0),
            // a break whose progress rose within the last 10 ticks still counts as going on for the dig grace, and the movement's
            // cancel lines say what the break was doing: in a flooded pocket a move was cancelled at its limit some 300 times in
            // 45 minutes at one stone (look 225, heel-199-mc1 r3), PathExecutor, HighWater.digStillGoing
            java.util.Map.entry("dig_grace_window", 1.0),
            // a night trip's give-up counts against the bed in the bag (bed_failed_hole) only when the buddy lay in it: a give-up
            // for the place ("standing in liquid") shut the bed out for the night and the buddy waited 11 minutes in the open
            // (look 220), NightSleepHook.countsAgainstTheBed
            java.util.Map.entry("bed_failed_slept", 1.0),
            // the portal's climb to the surface for the frame is given up after 2 game minutes with no gain in height, the frame
            // then goes in the rock where the buddy is: one climb was seen through for 45 minutes in a flooded pocket (look 225),
            // DefaultGoToDimensionTask.climbStuck
            java.util.Map.entry("portal_climb_stuck", 1.0),
            // the nether gold's search: once all its points are walked or left, the rings again round the feet (4 times a step at
            // most), else the step holds where it is: in each gap the parent walked to the blaze spawner on ways no rule checked,
            // a third of the step's time (look 227), TradeGold.search, TradeGoldRules.recentreDue
            java.util.Map.entry("gold_search_recentre", 1.0),
            // the nether gold step yields to a blaze by the trade's rule of look 28 (16 blocks in, 24 out, 2 s held, only while
            // the fight would take one): with no margin a blaze at the 16-block line flipped the tick between the dig and the
            // rods' camp walk each second and cut the fight's run off; three deaths by blazes in the step on 23 Nov,
            // FireResTradeRules.goldYields
            java.util.Map.entry("gold_blaze_yield", 1.0),
            // the nether gold step ends when no fold can be made any more (no crafting table in the bag or standing near, no
            // wood for one): its gold is nuggets only. a lost table left the fold beginning 45 times, each a craft wandering the
            // nether for logs, the end held back ten minutes at 84 ingots and 108 nuggets, TradeGoldRules.noTableEnd
            java.util.Map.entry("gold_fold_table", 1.0),
            // under the reserve of the kit's pickaxe the nether gold step's stone pickaxe digs the paths and the ore: the kit's
            // diamond one kept off them and the cheap one into the hotbar, as the branch mine does; without it the paths took
            // the diamond one from 245 uses to 0 with stone pickaxes in the backpack, TradeGold
            java.util.Map.entry("gold_kit_off_rock", 1.0),
            // the nether gold step's no-ore clock is cleared only by a target held 10 s: an ore dropped again at once for its
            // piglin restarted the 300 s clock three times and the step held 13.8 minutes at one spot, TradeGoldRules.noOreCleared
            java.util.Map.entry("gold_noore_keep", 1.0),
            // an ore the nether gold left for a piglin by it is held twice as long each time it is left again (90 s, 3, 6, 12
            // minutes): the same ores by the same piglins were walked to again and again (look 228), TradeGoldRules.piglinHold
            java.util.Map.entry("gold_piglin_hold_grow", 1.0),
            // in the nether with no usable pickaxe and too little cobblestone past the brewing stand's, a wooden pickaxe from the
            // bag's planks and sticks: the stone one alone was asked and every path was priced by hand for 40 minutes (look 230),
            // CollectBlazeRodsTask.netherPick
            java.util.Map.entry("nether_pick_wood", 1.0),
            // the lava escape's goal counts lava at head height too, in the cell and beside it: on a slope under a lava flow three
            // cells in a row were taken as out of the lava and the buddy burned in each (look 233), EscapeFromLavaTask.isSafeCell
            java.util.Map.entry("lava_goal_head", 1.0),
            // a gold round over by the no-ore clock while it held in place, with no ore and no search point gone to, is a dead end for
            // gold_rounds: three rounds held 5 minutes each at one spot with 0 gold (box 2 heel-221-mc2 r1), TradeGoldRules.stillEnd
            java.util.Map.entry("gold_round_still", 1.0),
            // the blaze spawner the rods came from is kept for the run: a rods task with no spawner (after a trip home) walks back to
            // it before any search, and the pick takes it before a nearer one (look 234: a new spawner across the lava sea, the
            // bridges 30 blocks short, a stall), SpawnerKeepRules
            java.util.Map.entry("spawner_keep", 1.0),
            // every walk to the blaze camp, the fire-proof one too, that comes no closer for 90 s while still beyond 8 blocks drops
            // its spawner for the run and the search takes over: 20 minutes on a ridge's tip across a lava-sea gap (look 235),
            // CampStallRules
            java.util.Map.entry("camp_stall", 1.0),
            // the first blaze spawner found is kept for the run too, not only one a rod came from: after a trip home phase 3 began
            // again with no spawner known and searched away from the one found before (4 of 9 phase-3 stalls on 22 Nov),
            // SpawnerKeepRules.keepFound
            java.util.Map.entry("spawner_keep_found", 1.0),
            // the exit's walk with fewer than 16 blocks it may place digs netherrack round the buddy first, up to 32: with 9 rods
            // and 1 cobblestone three portals were passed over in 20 minutes, every search "no further than 0 blocks" (look 238,
            // heel-232-mc3 r3), RouteRules.EXIT_RESTOCK_LOW
            java.util.Map.entry("exit_restock", 1.0),
            // (20 Dec 2026, off, under test) the same walk fills the bag to 144 on firm ground before a lava sea on its way, when it holds
            // fewer than 128, the fortress's walls included: exit_restock's moment came on the bridge, where nothing can be dug (ExitBank)
            java.util.Map.entry("exit_bank", 0.0),
            // the netherrack dig never takes a block of the column the feet stand on: on a pillar of the buddy's own every block
            // under the feet has the pillar under it and the break walks to its side, into the air (fortress a2's exit, a2-proef
            // r5: the pillar dug away for 2 minutes over the lava sea till a ghast's push threw the buddy off),
            // NetherRestock.underFeet
            java.util.Map.entry("restock_keep_column", 1.0),
            // (read by the buddy, Alto.routeHome) back in the overworld from the route's nether, a food run begun under the ground
            // goes up to the surface first: in a dead-end tunnel by the portal 716 searches got no further than 0 blocks (look 232)
            java.util.Map.entry("food_home_surface", 1.0),
            // a break that still goes on holds off the path's "not past movement N" timeout too, not only the movement's own, and
            // in water it may run 24 times the estimate: the high-water check cancelled a break the other check let run, 48
            // times in 45 minutes in a flooded pit, PathExecutor.digGrace (look 214, heel-187 r2)
            java.util.Map.entry("dig_grace_water", 1.0),
            // the brew errand passes over ring points beyond a rim it walked to its dead end (within 35 degrees of that end's
            // bearing from the spawner, at least half as far out): one rim walked four times in 40 s under two ghasts, then the
            // fall, CollectBlazeRodsTask, RouteRules.beyondDeadEnd (heel-183-mc2 r3)
            java.util.Map.entry("errand_dead_end", 1.0),
            // (off: test bal-onderweg, the critic's narrowed A of 20 Nov) the buddy's route takes a slime met at the diamonds or the
            // obsidian (M3.1, M3.2) along while no slime ball is in the bag, five minutes at most, three in an order (the buddy's
            // ObtainRoute.slimeWayDue; the gold gives way to one already)
            java.util.Map.entry("slime_on_way", 0.0),
            // (off: test slijmpost, the critic's B) the slime hunt first stands at a post 28 across from the nearest slime seen below
            // y 40 outside a swamp earlier in the run, within 128, at its height, 15 min at most, then digs as before, SlimePost
            java.util.Map.entry("slime_post", 0.0),
            // the nether keeps the bag's biggest stack of cobblestone or cobbled deepslate: a full bag threw the cobblestone out and
            // the gold step had no stone for its pickaxe, GarbageRules (21 Nov 2026, heel-145 r2)
            java.util.Map.entry("nether_keep_cobble", 1.0),
            // the breaker's dry spots to stand on reach one layer further down, five under the block: the dry top of a trunk in the sea
            // under one log left hanging was never asked, and the buddy swung from the water 288 times, DestroyBlockTask (look 197)
            java.util.Map.entry("land_spot_below", 1.0),
            // the stone pit with the buddy in water or no dry column at the feet: a walk of at most 30 s to the nearest dry spot
            // within 12 where a pit can begin, each spot once, three walks a task; a swamp start stood in water and never began
            // its pit, 6 minutes lost, MineAndCollectTask (look 198)
            java.util.Map.entry("stone_pit_dry", 1.0),
            // the branch mine's walk-outs of water firing in its own tunnel give the depth up, as the place watch's fire there
            // does: the remedy was the tunnel that failed, BranchMineTask (look 200)
            java.util.Map.entry("tunnel_wet_guard", 1.0),
            // a shimmy out of a block that ends still stuck counts a strike against the click's target, so the blacklist is reached:
            // a bucket's click on lava out of reach waited 7.5 minutes with one strike, InteractWithBlockTask (look 202)
            java.util.Map.entry("shimmy_strike", 1.0),
            // no station taken back while the danger meter is not calm, its clock standing still meanwhile: a table was broken with
            // the buddy's back to a zombie 7 blocks off, StationsBack (heel-144 r2)
            java.util.Map.entry("stations_back_calm", 1.0),
            // for gold, with a diamond pickaxe's diamonds in the bag, the next pickaxe is a diamond one (the bag's stone makes
            // none: a stone one takes no gold ore); with no wood in the bag the try ends as before (no trip up from the deep
            // with a worn pickaxe, look 127):
            // at 71 give-ups both iron pickaxes were broken, 29 held 3+ diamonds, 64 lacked the wood, BranchMineTask
            java.util.Map.entry("gold_pick_from_bag", 1.0),
            // the slime hunt keeps one branch mine for the whole hunt: a new one after each chase forgot the tunnel it was
            // in and began a new mine in the same cave about once a second, KillAndLootTask (look 118)
            java.util.Map.entry("slime_dig_keep", 1.0),
            // a ghast's ball that no tick of its way brings into the punch's window gets the shield while the shield still
            // has time to come up, not two ticks from the hit; a meal waits for a ball coming at the buddy: eight balls took
            // a run from 20 hp to 0 with the shield never in time, MobDefenseChain, GhastBallPlan (look 123)
            java.util.Map.entry("ghast_ball_plan", 1.0),
            // no take-along from the bed, and a night trip stopped with the buddy in bed gets up: a take-along a second after
            // "Sleeping." left the buddy in bed, every move cancelled, for five minutes till dawn, TakeAlongChain,
            // NightSleepTask (look 124)
            java.util.Map.entry("sleep_guard", 1.0),
            // a branch mine made one or two off the poke holes' fresh run goes on at that run's height: one made on the old
            // legs' head row after a pickup's climb turned in its own dug cells for 14 game minutes, BranchMineTask,
            // PokeMineTask (look 125)
            java.util.Map.entry("poke_level_keep", 1.0),
            // a take-along starts only on a block the miner would go for (below 15 armour an ore within 5): on raw iron farther
            // off it found no target, branch mined down and ended with nothing, TakeAlongChain (look 128)
            java.util.Map.entry("take_along_miner_takes", 1.0),
            // the fight due on a creeper after a run from it got nowhere sees the creeper: a swelling creeper is off the
            // hostile list, so the fallback never fired and the same run began 18 times in 7 minutes, CombatBrain (look 129)
            java.util.Map.entry("creeper_fight_sees", 1.0),
            // the gold mine's kit takes this much more wood, in planks, than one more pickaxe and the reserve (a stone pickaxe is a
            // plank's two sticks, about 130 blocks of rock): every gold try of heel-34 ended with no wood for sticks, 2 of 2 (64
            // of 71 give-ups before), the bag full of stone and diamonds, BranchMineTask, StickReserve
            java.util.Map.entry("gold_wood_planks", 24.0),
            // that wood fetched also when the gold phase begins underground (a cave at y -1 in heel-34 run 3, so no surface kit
            // at all), at most SURFACE_CAP and once an order as on the surface, BranchMineTask
            java.util.Map.entry("gold_wood_deep", 1.0),
            // a movement whose block still breaks more each tick is not timed out (600 ticks more at most): in water off the
            // ground a break takes 25 times the estimate and every cancel began it afresh, 132 cancels in 11 minutes in a water
            // pocket, PathExecutor (look 130, S171.9)
            java.util.Map.entry("dig_timeout_progress", 1.0),
            // obsidian found in the last 10 s still counts as found: a far natural block came and went about once a second and
            // each change switched between walking to it and a cast with no lava, six minutes, CollectObsidianTask (look 130)
            java.util.Map.entry("obsidian_seen_hold", 1.0),
            // that hold ends at once for the block of the buddy's own cast, once it is mined and picked up with no other obsidian
            // found: with nothing to mine the collect wandered for the 10 s and the next cast began where the wander stopped, so
            // the cast cell climbed a net 415 blocks over 84 casts, once from y -27 to the surface (CollectObsidianTask.held;
            // the read heel-obsidian-time, 26 Nov 2026)
            java.util.Map.entry("cast_hold_end", 1.0),
            // pool_cast (off): M3.2 casts at one cell by a lava pool, pinned for every block, and goes back to it after each:
            // the nearest pool in the band of the buddy's height, a cell 3 to 5 blocks west of it, its floor 1 or more over the
            // lava, no lava within 3 of the cell or the stand, the stand safe from a hit; natural obsidian only within 16 with a
            // floor under it; the old way after 60 s with no cell or 2 cells ruined, a new cell when a fight carried the buddy 24
            // off. the cell stood a median 33 blocks from its lava and the walk between was 27% of the phase, where 6 of 10
            // fatal fights began. the critic's change: the cell has its own test (LavaBreak on the cells dug, SafeStand on the
            // stand, sheltered), not the cast's cube of breakable blocks, and the pool on the frame's closed east side (PoolCast,
            // CollectObsidianTask; the read heel-obsidian-time, 26 Nov 2026). after the smoke of 27 Nov 2026: the cast's lava
            // fetch keeps to the pool (8 of the cell), a pool of 4 sources the fetch takes, a fetch with no lava in 30 s ruins
            // the cell, and only a fight (not a walk of the buddy's own) gives the cell up for distance
            java.util.Map.entry("pool_cast", 0.0),
            // hold_blaze_free (on, a fix of 24 Dec 2026): the blazes left out of the avoidance during camp_walk_hold's walk only. 12 of
            // its 52 walks in four days ended with no step closer, each after 18 to 35 searches of 2 s that found nothing: from ten
            // blocks straight under the camp the search went through 60000 cells and not up (dag12anker r8)
            java.util.Map.entry("hold_blaze_free", 1.0),
            // fireproof_blaze_avoid (off): while fire resistance holds (more than its last 30 s), Baritone's mob avoidance leaves
            // the blazes out. each blaze within 8 doubled a block's cost, so at the camp 3 below a spawner with 5-6 blazes about a
            // step cost 64-128 walks: the search to a blaze or a stand drained the fortress behind the camp for its full 2 s and
            // ended at "0.0 blocks", the blaze was banned and the brewed minutes went by with few rods (heel-256 t8: 0 rods in
            // 20 min at hp 20, 88 failed searches to the stands; the walk existed, the reverse search took 7 ms). under the
            // potion a blaze hurts by its bite alone, and the fight already prices it so; the spawner's own avoidance stays
            // (Avoidance.create; the read phase6-nopath-cause, 26 Nov 2026)
            java.util.Map.entry("fireproof_blaze_avoid", 0.0),
            // a plant or snow layer in a portal frame cell is broken by hand before the click: the ray stopped on its outline and
            // the click never went in; 5 of 15 dropped sites in one run's 34 minutes on a forest floor, ConstructNetherPortalObsidianTask (look 131)
            java.util.Map.entry("portal_frame_clear", 1.0),
            // a block on the ground beside a portal column before its third block, the stand a step up onto it: baritone's pillar
            // there never came and 9 of 15 sites were dropped in 34 minutes, ConstructNetherPortalObsidianTask (look 131)
            java.util.Map.entry("portal_frame_step", 1.0),
            // a deep wood fetch begun and cut off (a pickup, a fight) goes on in the next gold mine within SURFACE_CAP of its
            // begin: a fetch begun counted as done, so a pickup two seconds in left the gold mine without wood for 30 game
            // minutes, twice in one run, and the kit's diamond pickaxe dug the rock until it broke, BranchMineTask (look 132)
            java.util.Map.entry("gold_wood_resume", 1.0),
            // a poke mine's fallback tunnel within FALLBACK_SPELL of the last one keeps that one's heading: each fallback turned a
            // quarter the same way, so seven in a row walked a closed square in the same cave ground, 7 game minutes with no
            // gold, BranchMineTask (look 132)
            java.util.Map.entry("poke_fallback_straight", 1.0),
            // glow berries only on a vine within 8 blocks of the feet' height: the food step took an unarmoured buddy from y 60
            // to y -28 for them, two heel deaths in one evening, CollectFoodTask (read of 18 Nov 2026)
            java.util.Map.entry("glow_berries_level", 1.0),
            // a bed in the world taken only within 8 blocks of the feet' height, else one is crafted: a bed at y -16 had the
            // buddy dig down from y 77 into a cave, CollectBedTask (read of 18 Nov 2026)
            java.util.Map.entry("world_bed_level", 1.0),
            // a search that starts with the feet in a current may walk through the water within 5 blocks for 30 s, and the
            // executor wades through water instead of clicking at it: in a current with water on every side the search had no
            // first move, 14 minutes beside lava on an obsidian floor and the run stalled, FlowEscape (look 135)
            java.util.Map.entry("flow_escape", 1.0),
            // water falling on the feet or the head is a current too: in a flooded shaft no search found a way for five minutes,
            // FlowEscape.falling (realfort-trekzo7 r3, 2 Jan 2027)
            java.util.Map.entry("flow_escape_falls", 1.0),
            // (the buddy's route, ObtainRoute's M3.4 piece "raw gold") once no more gold is mined, the raw gold in the bag is
            // smelted before the portal: a piglin trades only ingots, and a run went through with 27 ingots and 12 raw gold
            // (goudsmoke3 run 4, 19 Nov 2026)
            java.util.Map.entry("gold_raw_smelt", 1.0),
            // the sea over us, once seen, holds within 16 blocks for 5 game minutes: the water was counted over the feet's column
            // alone and the frame's choice flipped once a second between a climb and the rock, 5 minutes, DefaultGoToDimensionTask (look 136)
            java.util.Map.entry("portal_sea_hold", 1.0),
            // a snow layer or a plant in the portal step's cell cleared by hand first: the click's ray stopped on the snow and two
            // snowy sites were dropped with 5 of 10 placed, ConstructNetherPortalObsidianTask (look 136)
            java.util.Map.entry("portal_step_clear", 1.0),
            // a climb for food that got no higher in 3 game minutes is given up and the order goes on with the bag's food; the deep
            // food rule waits 15 game minutes: one climb went back down its shaft ten times and into a cave, dead with 38 food
            // points in the bag, SurfaceFoodTask (look 137)
            java.util.Map.entry("food_climb_stuck", 1.0),
            // a step up out of water goes on while the feet bob one block under its start, jump held: each bob ended the one way out
            // of a four-deep pool under a stone roof, 12.6 game minutes at full health, MovementAscend (look 138)
            java.util.Map.entry("ascend_from_water", 1.0),
            // (19 Dec 2026, a fault fix, on) the back up before a step's block is placed goes along the step's line whatever the look,
            // and a body beside the step goes back to the source block's middle before it goes up, MovementAscend
            java.util.Map.entry("ascend_beside", 1.0),
            // (24 Dec 2026, a fault fix, on) a step's block placed from inside a nether portal: the eye out of the portal's plate first, PortalLean
            java.util.Map.entry("portal_lean", 1.0),
            // the branch mine's way out of water under a roof never picks the feet's own cell, and a dry cell reached while still in
            // the water is passed over: the feet's cell was picked every tick, 7118 times in 14 minutes, BranchMineTask (19 Nov 2026)
            java.util.Map.entry("mine_dry_not_feet", 1.0),
            // (his word, steering 200 of 19 Nov 2026) the trade's gold dug in the nether from nether gold ore, out of every
            // piglin's anger box, before the trade begins; the buddy's route then asks only the golden helmets' gold in the
            // overworld, where the mine took 10 to 20 gold a game hour, TradeGold
            java.util.Map.entry("nether_gold", 1.0),
            // the obsidian cast's spot looked for within 8 blocks when the cell underfoot fails, and walked to: the old way
            // wandered blind, 5.5 game minutes stood still in a cave under the sea with 9 of 10 obsidian, CollectObsidianTask (look 139)
            java.util.Map.entry("cast_spot_scan", 1.0),
            // sea ice over a frozen ocean is open water to the wanders' steer to land: four whole runs began on such a coast with
            // no tree in reach and walked out over the ice to drowned, guardians and a polar bear, LandFinder (19 Nov 2026)
            java.util.Map.entry("sea_ice_steer", 1.0),
            // a guardian is a shooter and a run at any hp: its beam was no projectile, so five beams in 10 s met no reaction,
            // MobReachability.isRanged, CombatBrain.tridentRun (19 Nov 2026)
            java.util.Map.entry("guardian_run", 1.0),
            // a creeper within 8 blocks is never one the stall rule leaves out: one round a cave corner was "stalled" a second
            // before it lit, MobReachability.stepsFor (19 Nov 2026)
            java.util.Map.entry("creeper_near_kept", 1.0),
            // a station's stand (the "better patch" walked to) never within 2 blocks of lava at its level or one below: a furnace
            // was put at a lava pool's edge and the first fight there knocked the buddy in, StationSpots.standpoint (19 Nov 2026)
            java.util.Map.entry("station_stand_lava", 1.0),
            // an arrow in the skeleton cover's shut hole: its open side cells walled from the bag (the pillbox's walls) before
            // any give-up; the hole was taken with its top alone checked, SkelCoverTask (19 Nov 2026)
            java.util.Map.entry("cover_side_wall", 1.0),
            // the food climb's clock counts only the time the climb runs: five minutes in a skeleton's cover gave it up on its
            // first tick back, with an empty bag, SurfaceFoodTask (look 140, 19 Nov 2026)
            java.util.Map.entry("food_climb_pause", 1.0),
            // with legitMine an ore's exposure is tested inside the block tracker's scan, before each type's budget of 25: under an
            // anti-xray in engine mode 2 every hidden block is sent as a random fake ore, so the 25 were fakes in the walls round
            // the feet and real ore with an open face a few blocks off was never known, BlockTracker (E1119-0905.7, 19 Nov 2026)
            java.util.Map.entry("ore_scan_exposed", 1.0),
            // a run's shield (a drawn bow or a raised trident while the run stands) never pauses the path, and none goes up while a
            // path is under way: the pause held the run still for two minutes under a drowned's tridents, MobDefenseChain (19 Nov 2026)
            java.util.Map.entry("run_shield_no_pause", 1.0),
            // in the water a shield never holds sneak nor pauses the path, and a drowned's raised trident raises none while a path is
            // under way: the stand sank the buddy and held it afloat 45 s under three drowned, MobDefenseChain (10 Dec 2026)
            java.util.Map.entry("water_shield_no_pause", 1.0),
            // on dry land, nothing committed and a path waiting, the stand for a drowned's raised trident lasts three seconds, then
            // the path goes on for ten: it stood two and a half minutes for one in the water ten blocks off, WaterShield (17 Dec 2026)
            java.util.Map.entry("land_trident_limit", 1.0),
            // (31 Dec 2026, a fix, on) the shield seated in a boat without sneak, which gets out of the boat (MobDefenseChain.inBoat)
            java.util.Map.entry("boat_shield_no_sneak", 1.0),
            // (31 Dec 2026, a fix, on) an item into the off hand by one swap, the shield with the most uses left (SlotHandler)
            java.util.Map.entry("offhand_one_click", 1.0),
            // in the nether the scaffold a placing task collects is netherrack alone: the squashed dirt-first task wandered the
            // nether for dirt while the frame home waited on one cell, PlaceBlockTask (10 Dec 2026)
            java.util.Map.entry("nether_scaffold_netherrack", 1.0),
            // (23 Dec 2026, a fault fix) every block the pather builds with counts as scaffold (PlaceBlockTask.getMaterialCount)
            java.util.Map.entry("scaffold_count_all", 1.0),
            // (23 Dec 2026, a fault fix) a far blaze in line starts no run while fire resistance lasts (BlazeFightRules.harmlessWatch)
            java.util.Map.entry("watch_fireproof", 1.0),
            // in the nether a block placed over or beside lava or a drop of 10 or more is cobblestone, blackstone or cobbled deepslate before
            // netherrack while the bag keeps more than 6 of them: a ghast's ball breaks netherrack, never those, and blew a bridge
            // over the lava sea from under the buddy's feet, a fall of 37 blocks, ThrowawayPicks.stoneFirst (10 Dec 2026). the stones
            // go ahead only of blocks a ball breaks (resistance under about 4): nether bricks or basalt stay ahead of them (10 Dec 2026)
            java.util.Map.entry("nether_bridge_stone", 1.0),
            // a dug-in cover holds only with the feet in its column: knocked 7 blocks off, the cave roof over the new cell read as the
            // hole's top and the cover stood without a swing under two zombies, CornerWallTask (19 Nov 2026)
            java.util.Map.entry("cover_in_column", 1.0),
            // a fault fix of 28 Dec 2026: a dig straight down is planned as if the hands were free (PathingBehavior.contextFor), and a
            // cover's dig whose path goes round fails at once (CornerWall.goesRound)
            java.util.Map.entry("dig_down_unpaused", 1.0),
            // a run from a crowd with a trident drowned, under the open sky, goes inland along the driest ray: the rerun from the
            // same shore origin went back along the water, CommittedRunTask (19 Nov 2026, F3)
            java.util.Map.entry("trident_run_inland", 1.0),
            // the trade's gold step keeps its ore while the buddy is more than 24 blocks from it, whatever piglins wander near it
            // meanwhile: asked from afar, the target changed every few seconds and no trip arrived, TradeGold (19 Nov 2026)
            java.util.Map.entry("gold_target_keep", 1.0),
            // the witch cover is held while the reason it was taken for (a witch within 16 that hit lately, or the poison) holds:
            // taken with no witch's line, its exit held at once and the cover flapped 57 times in 5 s, SkelCover (19 Nov 2026)
            java.util.Map.entry("witch_cover_hold_wanted", 1.0),
            // the trade's gold step ends with the pickaxes of iron or better down to 300 uses left in all: its trips through the
            // netherrack wore out every pickaxe, diamond included, and the run went on with none, TradeGold (19 Nov 2026)
            java.util.Map.entry("gold_need_pick", 1.0),
            // the trade's gold step: a hostile within 12 counts for 10 s after it was seen, so the fold and the dig no longer flip
            // every second as a mob comes and goes at the box's edge, TradeGold (19 Nov 2026)
            java.util.Map.entry("gold_danger_hold", 1.0),
            // the trade's gold step digs no ore lower than 10 blocks over the lava sea's top (4 before): a fall from a ledge by an
            // ore 6 over the sea ended in it, TradeGoldRules.bandLow (19 Nov 2026)
            java.util.Map.entry("gold_sea_margin", 10.0),
            // baritone's legit mine begun again runs away from the last few mines' branch points within 160 blocks, not only from
            // where the feet stand: it went back and forth through its own tunnel for 78 game minutes, MineProcess (19 Nov 2026)
            java.util.Map.entry("mine_branch_memory", 1.0),
            // a staircase step not reached in 10 s is refused for a game minute before the turn: the way pick turned straight back
            // onto it, 22 times in 4.6 minutes, BranchMineTask (19 Nov 2026)
            java.util.Map.entry("stair_stuck_refuse", 1.0),
            // three minutes at a portal frame clearing its inside with no end drop the site: water left in a frame after a douse was
            // aimed at as a flowing cell the bucket never clicks, 20 minutes, ConstructNetherPortalObsidianTask (19 Nov 2026)
            java.util.Map.entry("portal_clear_limit", 1.0),
            // a portal is never lit with a frame cell gone: lit so, it made fire in the frame, the douse filled it with water,
            // ConstructNetherPortalObsidianTask (19 Nov 2026)
            java.util.Map.entry("portal_light_whole", 1.0),
            // the branch mine's walk along turns a quarter when a step is not reached, at most three times between steps, before it
            // ends: it ended at its first step against water and the staircase went back to the same water, BranchMineTask (19 Nov 2026)
            java.util.Map.entry("away_step_turn", 1.0),
            // a second 'got nowhere' from one spot takes the vein's known cells out for five minutes: a pond's sand under water
            // came round one cell a minute for the whole five-minute limit, MineAndCollectTask (19 Nov 2026)
            java.util.Map.entry("stall_vein_still", 1.0),
            // the trade's gold step leaves an ore whose straight way is open to a fall in more than 2 columns: it went across the
            // lava sea on its own bridge and along basalt rims, and a ghast or a magma cube knocked the buddy off, TradeGold (19 Nov 2026)
            java.util.Map.entry("gold_way_open", 2.0),
            // the search for ore with none known leaves a ring point whose straight way crosses the lava sea: the search walk bridged
            // over the sea in 5 of 63 segments while the ore trips never did, TradeGold (21 Nov 2026, look 192)
            java.util.Map.entry("gold_search_way", 1.0),
            // the sticks the bag takes through the portal (read by the buddy, ObtainRoute's M3.4 piece "sticks"): eight stone
            // pickaxes for the gold step once the kit's pickaxes are at their reserve; with two sticks one was made and the step
            // ended with 60 cobblestone left (21 Nov 2026)
            java.util.Map.entry("nether_sticks", 16.0),
            // a failed search for a way to the ore gives it up at once, not after its minute on the tip of a bridge, TradeGold
            // (19 Nov 2026)
            java.util.Map.entry("gold_path_fail", 1.0),
            // the ore's minute starts again on arrival within 6 blocks: it ran out at the end of a long walk, TradeGold (19 Nov 2026)
            java.util.Map.entry("gold_clock_near", 1.0),
            // low on air in water: the swim to a near air cell first and kept, the break of the block overhead only with none:
            // the two took turns every tick as the feet bobbed, WorldSurvivalChain (19 Nov 2026)
            java.util.Map.entry("drown_escape_keep", 1.0),
            // a pillbox side left open is tried again every second, and with the rounds spent and a witch's line in, the dig:
            // a witch's splashes came through a side the box had given up on, SkelCoverTask (19 Nov 2026)
            java.util.Map.entry("pillbox_open_retry", 1.0),
            // a witch's line into the shut hole walls its open sides, as an arrow does, SkelCoverTask (19 Nov 2026)
            java.util.Map.entry("witch_side_wall", 1.0),
            // a fight's bail with a witch that hit lately takes the cover where it holds, and a witch's splash ends a run into
            // it as an arrow does, CombatCommit (19 Nov 2026)
            java.util.Map.entry("witch_cover_bail", 1.0),
            // skel_cover_bail: a fight's bail for low hp or arrows with a skeleton that shot us lately takes the cover where it
            // holds (no melee mob in contact unless shut in), as idle() does; off: only its note ("would cover"), CombatCommit
            // (23 Nov 2026, off: the first fight rule after steering 206, judged in a situation drill)
            java.util.Map.entry("skel_cover_bail", 0.0),
            // cover_exit_near: the skeleton cover's exit at the hp line ("no line for 5 s") waits until no skeleton stands within
            // its RANGE by position too, as the stall's exit does: shut in there is never a line, SkelCover (23 Nov 2026, off)
            java.util.Map.entry("cover_exit_near", 0.0),
            // the server's time packet never sets the client's game time back; the count holds still instead: a step back of a
            // few ticks began every "since" timer again, 20000 new poke mine runs in a day, ClockStep (19 Nov 2026)
            java.util.Map.entry("clock_no_step_back", 1.0),
            // a block the ocean rule turned down with its chunk in view stays out five minutes with the chunk out of view: a log
            // under the sea flipped in and out over a chunk border, the miner and the wander took turns, OceanRule (19 Nov 2026)
            java.util.Map.entry("ocean_rule_keep", 1.0),
            // the branch mine's staircase up with no floor under any way's step takes baritone's own way up and keeps it, as the
            // way down does: in a trial chamber each step was a goal over air, 32 game minutes for 23 blocks, BranchMineTask (19 Nov 2026)
            java.util.Map.entry("up_way_keep", 1.0),
            // the buddy's M3.4 counts the obsidian standing in its own frames nearby with the bag's: after a food run it mined its
            // own frame of 8 back out for want of 10 in the bag, the buddy's ObtainRoute (20 Nov 2026)
            java.util.Map.entry("frame_obsidian_counts", 1.0),
            // a climb to the surface for the portal frame holds off the next within 16 blocks for five game minutes, unless the feet
            // are more than 6 under the ground's top: the site search and the climb took turns every 4 s for 43 minutes,
            // DefaultGoToDimensionTask (20 Nov 2026)
            java.util.Map.entry("portal_climb_hold", 1.0),
            // the obsidian cast's walk back to its stand, once begun, goes on till within 24 blocks: the side of a chunk line with the
            // cast's chunks in built from 142 blocks off, and the walk and the build took turns, PlaceObsidianBucketTask (20 Nov 2026)
            java.util.Map.entry("cast_walk_latch", 1.0),
            // the buddy's portal phase gathers food by points too, under 120 up to 160: eight carrots met its count of eight food,
            // and the nether sent the buddy home under 36 points on arrival, the buddy's ObtainRoute (20 Nov 2026)
            java.util.Map.entry("m34_food_points", 1.0),
            // the lava fetch's open source outranks the lids 6 blocks further once it has: at 32 to the block the pick turned with each
            // first step, the lid and a pool taking turns for 20 minutes, CollectBucketLiquidTask (20 Nov 2026)
            java.util.Map.entry("bucket_outrank_hold", 1.0),
            // a gold step that ended short, or its gold all handed with no potion, digs again for the rest of the 96, up to 4
            // rounds in all, before the blazes without a potion: 13 of 26 failed nether runs went to the blazes without one, 9
            // after a step that ended with 0 to 28 gold, FireResTrade (20 Nov 2026)
            java.util.Map.entry("gold_rounds", 4.0),
            // the gold step under the pickaxe reserve digs on with a stone pickaxe, made from the bag's cobblestone when there is
            // none and no danger near, before it ends on "the pickaxes kept": 7 of 8 steps since gold_rounds ended there at 0 to
            // 54 gold, so no other round and no potion, TradeGold (20 Nov 2026)
            java.util.Map.entry("gold_stone_dig", 1.0),
            // a perch not yet on top never eats (the stance stays FIGHT): a bite pauses the clicks and the pillar goes nowhere;
            // 29 of 70 perch starts had a bite within a second, 18 of those went nowhere and 4 died on the floor, CombatBrain
            // (20 Nov 2026)
            java.util.Map.entry("perch_climb_no_bite", 1.0),
            // the slime chase measures the distance across, a slime more than 40 above or below left out: the client gets a slime
            // by its distance across, and one 45 across and 35 above (58 in 3D) was past the 48, KillAndLootTask (20 Nov 2026)
            java.util.Map.entry("slime_chase_flat", 1.0),
            // a sulfur cube is neutral (NeutralMobs): it attacks nobody, and one holding a block takes no harm from a blow; a
            // fight with one "in our way" ran almost 6 minutes and ended at 1.3 hp from arrows (20 Nov 2026)
            java.util.Map.entry("sulfur_cube_neutral", 1.0),
            // the shimmy out of a block under a goal walk (GetToYTask and the like) for 10 s at most, as InteractWithBlockTask's:
            // held by a drop beside the feet it stood 10.8 minutes on the way up to the portal, CustomBaritoneGoalTask (20 Nov 2026)
            java.util.Map.entry("goal_shimmy_limit", 1.0),
            // in the nether with no usable pickaxe left, the blaze task makes a stone one from the bag's cobblestone past the
            // stand's, with no danger near: the errand's walks wore out every pickaxe and the buddy stalled 32 minutes with 18
            // cobblestone in the bag, CollectBlazeRodsTask (20 Nov 2026)
            java.util.Map.entry("nether_pick_make", 1.0),
            // a branch mine whose driest way from the feet is wet gives the depth up at once: baritone breaks nothing beside water,
            // and the place watch's second fire came 2.2 to 3 minutes later, BranchMineTask (20 Nov 2026)
            java.util.Map.entry("mine_all_wet_leave", 1.0),
            // the branch mine's ice rule steps aside while the surface kit's walk for wood runs: the two took turns every tick on a
            // frozen lake's edge for 3.7 minutes, BranchMineTask (20 Nov 2026)
            java.util.Map.entry("ice_kit_first", 1.0),
            // the old placer's click that placed nothing counts as placing for 40 ticks in a row at most, then its progress check
            // and the spot's strike get the tick: it held a table in hand 23.5 minutes, PlaceBlockNearbyTask (20 Nov 2026)
            java.util.Map.entry("place_click_limit", 1.0),
            // a run from a creeper that kept coming back ended clear: the logs and ores by that creeper, or whose straight way from
            // here passes it, are out for a minute and a half. the task walked back past the same unlit creeper to the same oak
            // log every ~17 s for 4.8 minutes, CombatBrain (20 Nov 2026)
            java.util.Map.entry("creeper_way_ban", 1.0),
            // (21 Dec 2026, a fix, on) and the mobs by that creeper or past it, so a hunt picks another (CombatBrain.creeperWayBan;
            // nooit2 r51: the spider pursuit walked back to the creeper it had just run from)
            java.util.Map.entry("creeper_way_mobs", 1.0),
            // (23 Dec 2026, a fault fix) ...but not for the buddy's own fight with one of them (BanPolicy.creeperWayFight)
            java.util.Map.entry("creeper_way_fight", 1.0),
            // the nether pickaxe's craft aims at one more than the bag holds of that tool: a worn one in the bag made the craft
            // "done" before it began, and the gold step ended on the pickaxes kept in 6 of 13 nether runs, NetherPickTask (20 Nov 2026)
            java.util.Map.entry("pick_count_held", 1.0),
            // a magma cube let go by lava that has hit us since is not let go by lava again for 30 s: the fight goes on and the kill
            // task's shore walk takes the buddy off the rim; let go again and again, the route walked on beside it while it hit on,
            // 3 of 15 nether deaths, CombatCommit (20 Nov 2026)
            java.util.Map.entry("cube_let_go_once", 1.0),
            // (19 Dec 2026, a fault fix, on) the rim fight with a magma cube is over by its distance over the flat, not by its height
            // in a hop (CombatRules.rimDistance)
            java.util.Map.entry("cube_rim_flat", 1.0),
            // (20 Dec 2026, on) the shield for a magma cube that comes down on the buddy at an edge, up before it lands, with nothing
            // committed (CubeLanding). on the drill's bridge 22 of 22 cubes hit without it and 8 threw the buddy off, 0 of 16 with it.
            // off it only notes the ones it would raise for
            java.util.Map.entry("cube_land_guard", 1.0),
            // (20 Dec 2026, a fault fix, on) a magma cube counts as a cube where a Slime was asked for (CubeReach.sizeOf)
            java.util.Map.entry("cube_size_right", 1.0),
            // a magma cube counts as able to reach us from 4.5 above or below (it jumps about 4.1), not 3 like a walker, MobReachRules
            // (20 Nov 2026)
            java.util.Map.entry("cube_vertical_reach", 1.0),
            // in the skeleton cover but not shut in (a hole with no top, or still digging it), the aura's hands answer a melee mob in
            // contact that hit us: a zombie bit 5 to 8 s with no swing back in 3 of 16 early deaths, CombatBrain (20 Nov 2026)
            java.util.Map.entry("cover_contact_hands", 1.0),
            // while the skeleton cover's dig runs (in cover, not shut in, the dig's path going) the aura is all feet and no hands:
            // its sword and the dig's pickaxe traded the hand every tick, and a swap resets both the sword's charge and the block's
            // crack, so the 3-block dig took about 4 s against 2 with a zombie biting and no swing landing; a hole with no top
            // keeps the hands (cover_contact_hands), MobDefenseChain (24 Nov 2026)
            java.util.Map.entry("cover_dig_keep_tool", 1.0),
            // cover_melee_hold: the skeleton cover holds against adult zombie kinds, any number with the four cells at the eye's
            // height solid (top or not), one with a side of a pillbox under way still open, the next cell toward it; off: only its
            // note ("would hold"). one zombie at a pillbox not shut sent the buddy on the 24-block run, 9 of 18 deaths in the
            // cave drill, 7 with arrows in the back, CombatCommit, SkelCoverTask (24 Nov 2026, off)
            java.util.Map.entry("cover_melee_hold", 0.0),
            // run_break_line: under skeleton fire the committed run's search adds run_break_line_cost ticks to a cell's estimate
            // for each shooter within 18 with a line to it, so the way out leaves the lines early; the goal's end asks no line.
            // 9 of 18 deaths in the cave drill came in this run, 7 with arrows in the back, GoalCommittedRun (24 Nov 2026, off).
            // its "run shape" line goes out in both arms
            java.util.Map.entry("run_break_line", 0.0),
            java.util.Map.entry("run_break_line_cost", 20.0),
            // the fight's own target counts for the mid-fight bite whether or not the foe list holds it this tick: a cornered fight on a
            // spider read 'no melee mob within 4' and the buddy ate at hp 5.3 and 2.7 with the spider on it, CombatBrain (20 Nov 2026)
            java.util.Map.entry("fight_target_bite", 1.0),
            // a failed nether pickaxe craft is equal to no other: the fresh one after a failure was kept out as "equal" to the failed
            // child, which returned null every tick, and the gold step stood 19 minutes, NetherPickTask (20 Nov 2026)
            java.util.Map.entry("pick_fail_replace", 1.0),
            // the bucket's scoop keeps its source for 2 s while the eye is in reach, and 20 swaps with the walk to it give the source
            // up: the two took turns every tick for 6.4 minutes beside one lava source, CollectBucketLiquidTask (20 Nov 2026)
            java.util.Map.entry("scoop_hold", 1.0),
            // the heal hold ends once regen cannot happen (the bar under the regen line, nothing decent to eat): one stood 40 s at 3.2 hp
            // and hunger 16, RecoverHold (20 Nov 2026)
            java.util.Map.entry("hold_regen_check", 1.0),
            // a wart seen later in a room the brew errand gave up is out too: two in the same room were walked at again, 60 s each,
            // from a rim 40 above the fortress, CollectBlazeRodsTask (20 Nov 2026)
            java.util.Map.entry("wart_room_seen", 1.0),
            // the blaze corner picks only a blaze its leash keeps once the buddy steps out (the bite, or lure_keep_reach): one 3.4 to 4.5
            // off was picked and let go every 2 s for 6 minutes with no rod, BlazeFight (20 Nov 2026)
            java.util.Map.entry("corner_pick_leash", 1.0),
            // the buddy's night shelter gives up at sea with no land in its search's reach: a fresh 'to land first' failed every tick
            // for 17.5 minutes afloat, ObtainSafe (the buddy, 20 Nov 2026)
            java.util.Map.entry("shelter_sea_give_up", 1.0),
            // baritone walks on mud (14/16 high like soul sand, which it already took): a start on a mangrove swamp's mud had no move
            // at all for 14 minutes, MovementHelper (20 Nov 2026)
            java.util.Map.entry("walk_on_mud", 1.0),
            // in the lava the rim's shield and sneak are off: knocked into a pool, the run's guard held the feet still for 3 s while
            // forward, sprint and jump were held, CombatBrain (20 Nov 2026)
            java.util.Map.entry("rim_guard_lava_off", 1.0),
            // the skeleton pillbox gives up when no block went in within 3 s of building or the buddy was knocked off its spot twice
            // with none in: begun with skeletons in its cells, six arrows came in over 9 s, SkelCoverTask (20 Nov 2026)
            java.util.Map.entry("pillbox_no_block_give_up", 1.0),
            // with its rounds spent, a skeleton's line into the pillbox's open side digs in or gives up, as a witch's does: the
            // buddy stood 26 s at 1.5 hp in that line, SkelCoverTask (20 Nov 2026)
            // the witch's own line too where the ground does not dig (19 Dec 2026): it stood on there, SkelCover.standsInOpenBox
            java.util.Map.entry("pillbox_line_give_up", 1.0),
            // a dig straight down breaks the block under the feet only with the feet on its cell: a descend that landed 0.68 past
            // its cell left the buddy over a shaft, and the break dropped it 28 blocks, MovementDownward (20 Nov 2026)
            java.util.Map.entry("downward_on_cell", 1.0),
            // the skeleton pillbox's side over a drop gets a corner block beside it first, against the side wall already up, so it
            // has a face: the side toward a lower skeleton stayed open through both retry rounds, SkelCoverTask (20 Nov 2026)
            java.util.Map.entry("pillbox_corner_face", 1.0),
            // (23 Dec 2026, a fault fix) a side of the pillbox over a step down is filled from one lower (SkelCoverTask.nextBoxCell)
            java.util.Map.entry("pillbox_ledge_fill", 1.0),
            // (23 Dec 2026, a fault fix) a torch that keeps a side of the pillbox open is broken (SkelCoverTask.torchCell)
            java.util.Map.entry("pillbox_break_torch", 1.0),
            // (1 Jan 2027, off) a mob in the pillbox's last open side is struck out of it, not waited for (SkelCoverTask.strikeOut): in
            // trial runs 5 of 8 such boxes were shut, one was left for a fight; six and none were asked for
            java.util.Map.entry("box_strike_cell", 0.0),
            // (1 Jan 2027, a fault fix) no pillbox around a cell with no floor, the body on the edge of the block beside it: it goes up on
            // that block (SkelCoverTask.carrier)
            java.util.Map.entry("box_own_floor", 1.0),
            // (23 Dec 2026, a fault fix) a witch's pillbox is shut at the feet's height too (SkelCoverTask.nextBoxCell, sideOpen)
            java.util.Map.entry("pillbox_feet_too", 1.0),
            // (23 Dec 2026, a fault fix) a wall's block goes into a cell with grass in it: the click stops on the grass (CornerWallTask)
            java.util.Map.entry("wall_through_grass", 1.0),
            // (23 Dec 2026, a fault fix) a wall's block goes against leaves too, no sturdy face but a full block (CornerWallTask.takesBlock)
            java.util.Map.entry("wall_on_leaves", 1.0),
            // (23 Dec 2026, a fault fix) the camp walk's give-ups wait while a whole path leads round to the camp (CampWholeWay)
            java.util.Map.entry("camp_whole_way", 1.0),
            // (23 Dec 2026, a fault fix) no hunt from the surface for an enderman in a cave under the sea (SeaRoof)
            java.util.Map.entry("sea_roof_skip", 1.0),
            // (23 Dec 2026, a fault fix) of two lit creepers the shield faces the one that blows first (CreeperStep)
            java.util.Map.entry("creeper_fuse_first", 1.0),
            // (23 Dec 2026, a fault fix) a run afloat goes to a shore clear of the witch, creeper or trident (RunShore, CommittedRunTask)
            java.util.Map.entry("run_shore_clear", 1.0),
            // (25 Dec 2026, a fix: a shore not among the crowd first, CommittedRunTask.noCrowd)
            java.util.Map.entry("run_shore_crowd", 1.0),
            // (25 Dec 2026, a fix: the kit's armour on before the next chest with a monster near, BasePack.dressFirst)
            java.util.Map.entry("pack_dress_first", 1.0),
            // (25 Dec 2026, a fix: off the base's box before a staircase down is cut, BranchMineTask.offBase)
            java.util.Map.entry("stair_off_base", 1.0),
            // (1 Jan 2027, a fault fix) and off the base's own floor where that is wider than the box (BranchMineTask.offFloor)
            java.util.Map.entry("stair_off_floor", 1.0),
            // (1 Jan 2027, off) two rim fights in a row with magma cubes below the edge and no blow: all of them are let go (RimChain). the
            // stand it ends was seen once in some 200 games and no drill brought it back, and in the drill a walk on above cubes let go
            // alive ended in the lava once in four runs: nothing shows it is safe
            java.util.Map.entry("rim_chain_let_go", 0.0),
            // (1 Jan 2027) the third shelter from a ghast that never moves: four arrows at it from safe ground first (StillGhast)
            java.util.Map.entry("ghast_still_bow", 1.0),
            // (1 Jan 2027) a stay in a ghast's sight, no cover from it: after three seconds the bow from the stand, with a lead (StayBow)
            java.util.Map.entry("ghast_stay_bow", 1.0),
            // (1 Jan 2027, a fault fix) the shelter before a crossing ends on what it begins on: a ghast with a line to the buddy or the crossing
            java.util.Map.entry("ghast_before_sight", 1.0),
            // (25 Dec 2026, a fix: the fish hunt's water has a height, FishSwim.under)
            java.util.Map.entry("fish_hop_height", 1.0),
            // (23 Dec 2026, a fault fix) a shore to flee or heal on is no cliff top: 6 above the feet at most (RunShore.low)
            java.util.Map.entry("shore_low", 1.0),
            // (23 Dec 2026, a fault fix) a blaze rod on the ground with no path to it is left for 30 s, not 2 minutes (BanPolicy.noPath)
            java.util.Map.entry("rod_ban_short", 1.0),
            // (23 Dec 2026, a fault fix, the critic's narrow form) with rods in hand and every spawner dropped for the run, the one whose
            // camp was reached is taken back before the sweep walks off (CampStallRules.lastBack)
            java.util.Map.entry("last_camp_back", 1.0),
            // (23 Dec 2026, a fault fix) out of the boat when every path ends on the water at one place for 10 s (BoatTrip.Stays)
            java.util.Map.entry("boat_stay_limit", 1.0),
            // no brewing stand and fewer than its 3 stone in the bag: no brew (the route's fallback, as without the cream), never
            // the stand's craft out of the shut box: 3 of 3 such brews died in the open, CollectBlazeRodsTask (20 Nov 2026)
            java.util.Map.entry("brew_stand_stone_gate", 1.0),
            // the route's no-brew line said in a run holds past a new order of rods in that run: the order set again began the
            // cream errand anew, 9 minutes round the fortress over the spawner, RouteRules (20 Nov 2026)
            java.util.Map.entry("route_nobrew_keep", 1.0),
            // a poke mine's turn with nothing dug since the last segment counts as an empty segment for poke_empty_new_run: the
            // walk back down its own connector flipped between the two ends for 2 minutes, PokeMineTask (20 Nov 2026)
            java.util.Map.entry("poke_turn_empty", 1.0),
            // the gold step's stone pickaxe leaves the brewing stand's stone (brew_keep_stone) in the bag, as the boxes do:
            // the brew found 0 of 3 and was skipped, TradeGold.bagOf (21 Nov 2026)
            java.util.Map.entry("gold_keep_stand_stone", 1.0),
            // a log beside planks, wooden stairs, slabs, fences or a banner is part of something built (an outpost's tower, a
            // house), never a tree to chop: BuiltLog, MineAndCollectTask.usable (21 Nov 2026)
            java.util.Map.entry("built_log_skip", 1.0),
            // water the flow box lets the search walk through is waded with dry feet too, never clicked at till the movement
            // times out: FlowEscape.boxPasses, Movement.prepared (21 Nov 2026)
            java.util.Map.entry("flow_box_wade", 1.0),
            // in the flow box, water at the feet's or the head's height no longer stops a dig beside it: a one-cell pocket
            // with a current at the feet had no first move for 35 game minutes, FlowEscape.digPasses (realfort-mobs12 r47, 14 Dec 2026)
            java.util.Map.entry("flow_escape_dig", 1.0),
            // a hurt that leaves the feet on none of the path's movements, on a rim over a drop of 4 or lava, ends the path: the
            // stale movement's jump from 2 blocks off its source lifted the feet out of the edge's sneak and the knock carried the
            // body off fortress b3's rim, RimHurtReplan, PathExecutor (realfort-t2e r139, 15 Dec 2026)
            java.util.Map.entry("rim_hurt_replan", 1.0),
            // a mob under a block high and wide (a cave spider, a baby zombie) passes a 1-high gap, so for it a side of the
            // buddy's spot is shut only with the feet and the head cell blocked; and a mob within 1.5 that touches the buddy is
            // never out of reach for an enclosure: a cave spider ruled 'enclosed' bit 11 s unfought, MobReachRules.isEnclosedSmall
            // (realfort-mobs13 r11, 15 Dec 2026)
            java.util.Map.entry("enclosed_small", 1.0),
            // a parked fortress (sweep_walk_park) is offered again after 4 minutes with no other fortress known, a cell finished
            // or not: b8's walk, broken three times by skeletons, was parked and the sweep spent 17 minutes on two cells it never
            // finished, NetherSweepPlanner (realfort-t2e r164, 15 Dec 2026)
            java.util.Map.entry("sweep_park_time", 1.0),
            // a danger holds back a due end of the gold step for a fold for a minute at most: magma cubes out of reach held it 19
            // minutes with 45 nuggets, TradeGold, TradeGoldRules.endHeld (realfort-randklap-proef r1, 15 Dec 2026)
            java.util.Map.entry("gold_end_hold_cap", 1.0),
            // (the maintainer's word, 15 Dec 2026) in the overworld a water bucket stays on the hotbar while a path runs, so a fall is
            // caught without a swap from the bag first, InventoryBehavior (realfort-parel-proef r3, 13 Dec 2026)
            java.util.Map.entry("water_bucket_hotbar", 1.0),
            // a night trip that gave up (the night did not pass) leaves its bed out of the buddy's count for the night's hole:
            // NightSleepHook.bedGaveUpTonight, Obtain.holeNight (21 Nov 2026)
            java.util.Map.entry("bed_failed_hole", 1.0),
            // the neutral pick's pickaxe hits no more than 2 less than the weapon: WeaponPick.pickHitsEnough (21 Nov 2026)
            java.util.Map.entry("neutral_pick_floor", 1.0),
            // (28 Dec 2026, a fault fix) a calm neutral two or more blocks over or under the fight does not count (calm_level), and one
            // that did still counts for a second (calm_hold): the weapon changed with every knock and hardly a swing went out (SwordSwing)
            java.util.Map.entry("calm_level", 1.0),
            java.util.Map.entry("calm_hold", 1.0),
            // a wither skeleton as the fight's target is a melee foe to the bite gate (fight_target_bite), CombatBrain (21 Nov 2026)
            java.util.Map.entry("wither_target_melee", 1.0),
            // a melee mob that hit us in the last 5 s is never "can't reach us": MobReachRules.hitKeeps (21 Nov 2026)
            java.util.Map.entry("hit_keeps_reach", 1.0),
            // a creeper whose fuse burned in the last 10 s is never "can't reach us": MobReachRules.litKeeps (17 Dec 2026)
            java.util.Map.entry("lit_keeps_reach", 1.0),
            // the take-along never digs the block under the feet or the one under it: TakeAlongRules.underFoot (21 Nov 2026)
            java.util.Map.entry("take_along_not_underfoot", 1.0),
            // the creeper step's last fallback, the one-down hole, gets its top shut over the head: CornerWallTask.creeper (21
            // Nov 2026)
            java.util.Map.entry("creeper_hole_cap", 1.0),
            // the poke mine's empty-segment rule beginning a new run RESETS times in a game minute falls back to the old tunnel:
            // PokeMineTask.emptyLoop (21 Nov 2026)
            java.util.Map.entry("poke_loop_fallback", 1.0),
            // three portal-site climbs within the hold's time hold the next whatever the depth: DefaultGoToDimensionTask.climbLoop
            // (21 Nov 2026)
            java.util.Map.entry("portal_climb_loop", 1.0),
            // the slime hunt chases a slime within 48 blocks and keeps it 5 s past the last sight; a farther or banned one leaves
            // the mine digging: one hopping across the edge of the client's list flipped the chase and the mine every 1 to 4 s,
            // KillAndLootTask (20 Nov 2026)
            java.util.Map.entry("slime_chase_near", 48.0),
            // a block's break, once begun, lets a step that is mid way finish to its first safe tick before the path goes: a
            // diagonal round a corner over the lava sea, cut short, slid the buddy off a rim, DestroyBlockTask (20 Nov 2026)
            java.util.Map.entry("destroy_start_safe", 1.0),
            // a pillbox roof-row block on a wall's top is left to the jump that places it: the step to the front cell's middle
            // cut every jump, and the support block on a bent box's back wall never went in under blazes, BlazePillboxTask
            // (20 Nov 2026)
            java.util.Map.entry("roof_jump_keep", 1.0),
            // the pillbox's step to a cell's middle walks uncrouched with the feet a block or more over the cell, so it drops in:
            // crouched it held the buddy on its own wall's edge in the blazes' fire, BlazePillboxTask (20 Nov 2026)
            java.util.Map.entry("centre_drop_in", 1.0),
            // the obsidian cast's frame with no block it may place frees the cobblestone above 16 and the deepslate from the
            // reserve the kit's finished tasks left behind: "every throwaway we have is protected" with 56 cobblestone held, six
            // casts failed in 5.6 minutes, PlaceObsidianBucketTask (20 Nov 2026)
            java.util.Map.entry("cast_free_stone", 1.0),
            // a user task finished on its chain's tick pops the behaviour levels its tasks left, down to the runner's own: their
            // reserves added up over the kit's tasks and locked the stone, UserTaskChain (20 Nov 2026). On since its two smokes
            // (7 runs, one through the nether and out with 9 rods): no 'every throwaway we have is protected' (in 21 of 209
            // game logs of 20 Nov without it), only surplus thrown
            java.util.Map.entry("root_done_unwind", 1.0),
            // three poke-mine segments in a row with nothing dug start a new run into rock not dug yet: a cave on both sides
            // turned the run back onto its own tunnels, 188 legs in 12 minutes with no block dug, PokeMineTask (20 Nov 2026)
            java.util.Map.entry("poke_empty_new_run", 1.0),
            // no climb to the surface for the portal's frame while the portal task fetches obsidian: the fetch went down to y -55 and
            // the climb took the buddy back up every 4 s, 306 times in 46 minutes, DefaultGoToDimensionTask (20 Nov 2026)
            java.util.Map.entry("portal_fetch_no_climb", 1.0),
            // the obsidian cast keeps its frame's cells from breaking only once its buckets are in the bag: in a pocket one wide
            // the fetch for the lava bucket could neither place nor dig its way out, 45 minutes, PlaceObsidianBucketTask (20 Nov 2026)
            java.util.Map.entry("cast_frame_fetch_free", 1.0),
            // the drown escape takes an air cell over the feet only with an open column under it: the cells on top of the ice had
            // no path, each was banned in turn and the break overhead never ran, WorldSurvivalChain (20 Nov 2026)
            java.util.Map.entry("drown_open_column", 1.0),
            // a block's place resets its progress check after a failure, so the try from above gets more than one tick: the buddy
            // went back to the same stand with no face to click for 4.3 minutes, PlaceBlockTask (20 Nov 2026)
            java.util.Map.entry("place_fail_reset", 1.0),
            // the buddy's full-bag throw (ObtainSafe.junkSlot) keeps the brewing stand's stone in all its kinds as it kept
            // cobblestone: a stack of cobbled deepslate, the bag's only stand stone, was thrown in the nether and the brew found
            // 0 of 3 (4 of 5 heel runs read; 8 of 12 such runs died to blazes), ObtainSafe.overflowSlot (24 Nov 2026)
            java.util.Map.entry("stand_stone_junk_keep", 1.0),
            // spare_shield_m2 (read by the buddy, ObtainRoute's M2.2 piece "spare shield"): a second shield at the tools' table
            // visit, from an iron ingot and the bag's wood alone. 17 of 53 overworld deaths after M2.1 had no shield left (close
            // creeper blasts wear one out in 7-13), and the shield again needs makings the bag seldom holds (24 Nov 2026)
            java.util.Map.entry("spare_shield_m2", 1.0),
            // a fire resistance potion is never thrown for room nor pushed out by a core drop, in any task: the rods task's keep
            // ends with it, and a food trip home threw a traded splash potion out in the overworld; back at the spawner the
            // one left gave 1 rod (FireResTradeRules.keptAlways, 25 Nov 2026)
            java.util.Map.entry("fireres_keep", 1.0),
            // the nether gold step's dry clock (nether_gold_dry_s) restarts only on this many gold more, not on any nugget: a dig
            // gaining under a gold a minute, piglins sending it off ore after ore, never ended and the run stalled there (3 of 9
            // nether stalls of heel-252/253); 0 is the old way, TradeGoldRules.dryRestart (25 Nov 2026)
            java.util.Map.entry("gold_dry_step", 8.0),
            // an order of two blaze rods or fewer digs 48 gold for the trade instead of 96 (TradeGoldRules.targetFor, 27 Dec 2026)
            java.util.Map.entry("gold_small_order", 1.0),
            // (27 Dec 2026, on; read by the buddy, Alto.pack) a blaze order with no fire resistance to be had at home packs up to 96 of
            // the base's gold ingots (48 for two rods or fewer) for the trade (ObtainKit.tradeGold): digging them took 22 to 31 minutes of a run's 40
            java.util.Map.entry("pack_trade_gold", 1.0),
            // the wander starts or keeps no shimmy beside a drop: the shimmy holds still there and the wander handed it back
            // every tick, a deadlock of 5 minutes on a rim till the run stalled (TimeoutWanderTask, 25 Nov 2026)
            java.util.Map.entry("shimmy_drop_skip", 1.0),
            // the fire-proof camp at the pillbox's open side, a walk that comes no closer in 30 s: that side is shut out and the
            // camp goes by the spawner. none of the camp walk's give-ups fit a door within 8 blocks with no way up to it: 171
            // searches in 18 minutes, the three brewed potions drunk for no blaze (heel-252-mc1 run 11, 25 Nov 2026)
            java.util.Map.entry("fireproof_door_giveup", 1.0),
            // a melee hit ends the night trip's stand-down of mob defense in every stage, not on the climb alone: the bed taken
            // back at the surface took 8 zombie hits in 5 s with no defense, 20 to 7 hp (NightSleepHook, 25 Nov 2026)
            java.util.Map.entry("sleep_melee_any", 1.0),
            // (read by the buddy, Alto.spareShield and shieldToEquip) outside the overworld a shield's makings are iron ingots, as
            // many as the bill asks, never raw iron: its smelt asked fuel and the bill went home through the portal for logs,
            // and back in the nether the route began at its gold again (heel-253-mc1 run 22, 25 Nov 2026)
            java.util.Map.entry("nether_shield_ingots", 1.0),
            // obsidian_no_sky (off, the block onderdak): M3.2 stays out from under the open sky: no cast where the sky light
            // reaches or in the deep dark, natural obsidian only near, in the own height's band and roofed; under the sky with no
            // roofed cell near, down 16 blocks before any wander (CollectObsidianTask, 25 Nov 2026)
            java.util.Map.entry("obsidian_no_sky", 0.0),
            // a no-brew for want of cream ends when cream comes after all: a cream drop close by is picked up, and cream with the
            // wart in the bag brings the brew back, once a run (2 of 23 no-cream runs got cream after the no-brew and fought the
            // other rods without a potion; CollectBlazeRodsTask.noBrewCream, 25 Nov 2026)
            java.util.Map.entry("nobrew_cream_reopen", 1.0),
            // (27 Dec 2026) no errand for a cream alone with a fire resistance potion in the bag (BrewErrandRules.creamNotWorth)
            java.util.Map.entry("errand_potion_skip", 1.0),
            // a magma cream drop is picked up in the route's phases 1 and 2 too (the gold dig, the trade; within 8 while trading),
            // while the bag has neither cream nor a slime ball and the brew is to come: the gold dig took the tick within 2 s of a
            // fight's cube dropping its cream, twice (heel-253-mc3 r14; CollectBlazeRodsTask.creamDropEarly, 25 Nov 2026)
            java.util.Map.entry("cream_pickup_any", 1.0),
            // cook_raw_m2 (read by the buddy, ObtainRoute's M2.2 piece "cook raw meat"): the raw meat the bag carries is cooked in the
            // bag's furnace at the end of M2.2, before the deep, as far as the bag's fuel goes (CookCarriedMeatTask): 9 of 29 heel
            // runs went down with 9 or more raw pieces, and 5 of 16 obsidian deaths had run out of food (25 Nov 2026)
            java.util.Map.entry("cook_raw_m2", 1.0),
            // a block that is the box's last floor while another column under the box has no floor is stepped off before it is
            // broken (DestroyBlockTask.lastSupportOverDrop): the centre-distance test missed a box on the ore's last edge over a
            // 29-block shaft, and the buddy mined the ore it hung on (heel-254-mc3 r1, 25 Nov 2026)
            java.util.Map.entry("last_support_step", 1.0),
            // spare_shield_wood (read by the buddy, Alto.spareWoodKeep): the spare shield's planks kept from the furnace from the
            // armour phase until the spare shield is made or tried (WoodFuel.keepForShield): it was passed over for want of wood
            // on all but one lane of 24 (25 Nov 2026)
            java.util.Map.entry("spare_shield_wood", 1.0),
            // on the route, gold in the bag begins the trade by the fortress or a blaze too (FireResTradeRules.fortressStops): a
            // gold dig that ended by the fortress with 14 to 38 gold left the trade unbegun, and the first rods were fought with
            // no potion (3 runs of heel-254/255, 25 Nov 2026)
            java.util.Map.entry("trade_at_fortress", 1.0),
            // (off: test of 27 Nov 2026, BlazeFightRules.holdPocket) the pocket's hold only with a blaze on the buddy, when there
            // is no fire resistance: with none on it the hold turned the burn's or the heal's run into the camp's looks and lures
            java.util.Map.entry("pocket_needs_foe", 0.0),
            // the bag keeps the brewing stand's stone (cobblestone, blackstone or cobbled deepslate, brew_keep_stone of them) from
            // the room-making in either dimension, and the rods task's reserve holds all three from the walks: 14 of 102 heel
            // brews (24-27 Nov 2026) ended with no stone for the stand, GarbageRules.keepStandStone, CollectBlazeRodsTask
            java.util.Map.entry("stand_stone_keep", 1.0),
            // (off: test vroegdrank of 28 Nov 2026, RouteRules.fightNear) the spawner fight, for the kept potion's sake, begins
            // this many blocks from the spawner (10 off), and its let-go waits while a melee foe is within 3
            java.util.Map.entry("route_fight_near", 0.0),
            // (off: test C4 of 28 Nov 2026, WitherTurnHold) a run that begins with a wither skeleton in reach waits behind the
            // shield, faced to it, for its swing (or 25 ticks), then turns: 18 of 63 of their hits at the spawner landed in the
            // run's first second
            java.util.Map.entry("wither_turn_swing", 0.0),
            // from the route's exit phase on no potion is kept for the blazes (CollectBlazeRodsTask.exitFree): a kept potion burned
            // a run with 9 rods to death in lava on the way out (heel-259 r32, 28 Nov 2026)
            java.util.Map.entry("route_hold_exit_free", 1.0),
            // the blaze camp's ring pick passes over the spots the walk gave up (LavaShore.Skip): the same spot came straight
            // back after every corner give-up, which also started the stall clock over (heel-258-mc1 r15, 28 Nov 2026)
            java.util.Map.entry("camp_ring_shut", 1.0),
            // (the buddy's Alto.goldEquipCapped) in the overworld the golden boots are asked at most three times in two minutes:
            // taken off again after every equip, the ask looped 37 minutes under a portal (heel-258-mc3 r13, 28 Nov 2026)
            java.util.Map.entry("gold_equip_cap", 1.0),
            // the fight's shield stays up on the walk up to a melee target (CombatRules.fightShieldDown): down until contact it
            // came up too late for the first blow of 110 in 120 landed wither skeleton blows (28 Nov 2026)
            java.util.Map.entry("fight_shield_melee_walk", 1.0),
            // his yes of 28 Nov 2026 (steering 211): a fight by a magma cube on a rim with no step off walks back along the way it
            // came to ground with no lava near (AbstractDoToEntityTask.cubeTrailBack); a cube's landing knocked the buddy into lava
            // from such a rim twice in a night
            java.util.Map.entry("cube_trail_back", 1.0),
            // a fix of 28 Nov 2026: a ring point given up from a rim backs off at once, and with no firm ground within 64 back
            // along the way came (RimRetreat); the brew errand stood three minutes at the tip of a 75-block bridge of its own
            // till a ghast's ball knocked the buddy into the lava sea
            java.util.Map.entry("rim_trail_back", 1.0),
            // a fix of 28 Nov 2026: the gold step's hold with no search point left walks off a rim first, and ends the step at
            // once with nowhere firm to go (TradeGold, TradeGoldRules.RIM_HOLD_END): 12 of 94 holds on a rim died in the hold
            java.util.Map.entry("gold_hold_off_rim", 1.0),
            // (on since 29 Nov 2026: the A/B block kruit confirmed it, home with the gunpowder 21 of 30 against the sword's 5 of 30)
            // an order whose item drops from creepers (gunpowder, tnt's gunpowder)
            // hunts them with the bow, a bow and arrows in the bag: shot from 6 to 16 with a clear line, let walk in, a step back
            // to 8 inside 6, never shot lit or with charge in the fuse, no walk within 5 of a creeper; the order gives up alive after
            // 2 blasts that hurt or 10 game minutes of the hunt without a gunpowder (CreeperBowHunt, CreeperBowHuntTask). the sword
            // hunt never landed: a stocked-base smoke lit 27 creepers for no kill, six blasts in 3.5 minutes and a death
            java.util.Map.entry("creeper_bow_hunt", 1.0),
            // (off: the witch fight before the cover, 29 Nov 2026) a witch within 4 with a line is fought with the sword or the axe
            // before any cover, dig or run, and the fight is not left for low hp while the witch stays within 5 with a line; never
            // out of a shut box, under weakness, with a creeper close, lava near or another shooter's line, and the witch is never
            // walked after (WitchRules.closeFight, CombatCommit). a draw run at 6.8 hp took the witch cover with the witch 1.2 to 1.9
            // off; the hands were off while the pillbox went in, the hole stayed open, and its harming potions killed the buddy
            java.util.Map.entry("witch_close_fight", 0.0),
            // (on at 3 since 18 Dec 2026: realfort-heks6, 25 pairs against 0, every witch with a skeleton beside it: 19 s of defence a
            // witch against 50, 3.5 hp lost a witch against 11.6, no death against 3; the bar set beforehand was a third fewer seconds
            // and no more hp) 1: for 20 s after a witch's cover is left with the hp back, a witch in sight within 10 on about the
            // same floor is walked up to and fought: 16 hp or more (18 poisoned), a blade, no weakness, no creeper close, no lava, no
            // other shooter's line, no second melee mob within 8, no raid; let go when not reached in 6 s or out of sight for 2
            // (WitchRules.strike, CombatCommit). of 44 such exits in five days 21 took the same witch's potions within a minute, two
            // deaths. 2: on sight and after a hit too, before any cover, once a minute a witch. 3: past the line of one plain skeleton
            // or stray too, in 16 armour or more
            java.util.Map.entry("witch_strike", 3.0),
            // (22 Dec 2026, a fault fix, on) with more than 2 hp of poison still to come and the witch's cover to be had, no strike at a
            // witch out of reach: the cover first (CombatCommit.strikePoisonHolds)
            java.util.Map.entry("witch_strike_poison", 1.0),
            // (23 Dec 2026, a fault fix, on) a strike at a witch that a bite of a plain melee mob took over counts as not struck, once a
            // minute a witch: it may start again once that mob is dead (CombatCommit.strikeBitten)
            java.util.Map.entry("strike_rearm_bite", 1.0),
            // (23 Dec 2026, a fault fix, on) the same for a strike that the run from a creeper ended (CombatCommit.strikeByCreeper)
            java.util.Map.entry("strike_rearm_creeper", 1.0),
            java.util.Map.entry("strike_rearm_blind", 1.0),
            // (23 Dec 2026, a fault fix, on) a cover that failed only for being off the ground is asked again after half a second, twice
            // in 10 s, in place of 10 s; the strike at a witch with poison to come waits for it (SkelCover.failRetry)
            java.util.Map.entry("cover_ground_retry", 1.0),
            // (23 Dec 2026, a fault fix, on) a fight left with a witch's hit just taken, off the ground so that no cover could be dug, asks
            // for the cover once more within a second, on landing (CombatCommit.coverOwed): the run went on for its whole length
            java.util.Map.entry("cover_owed", 1.0),
            // (23 Dec 2026, a fault fix, on) the cover from a witch where the ground will not dig is not refused for a zombie over 8
            // blocks off or another plain melee mob over 12: the box is shut before it is here (CombatCommit.coverFarMelee)
            java.util.Map.entry("cover_zombie_far", 1.0),
            // (22 Dec 2026, a fault fix, on) no strike at a witch further than 4.5 that the walk to a mob refuses (banned for want of a
            // path): of 91 strikes in 6 days 8 began at one, stood in its line for up to 6 s, 6.1 hp lost against 2.0, none dead
            java.util.Map.entry("strike_no_way", 1.0),
            // (20 Dec 2026, on since 23 Dec, a fault fix: 4 firings in its smoke, none dead after) the run for a creeper that keeps coming back ends once no creeper is listed
            // and a witch is: mobs18 r44 ran on 22 s in a witch's line after the creeper had blown, harming on the back until dead;
            // idle gives the witch's next hit to the cover again (CombatCommit.run). The critic's change of 20 Dec 23:30: not the
            // cover refusing the run, the run ending with its creeper
            java.util.Map.entry("creeper_gone_run_end", 1.0),
            // (23 Dec 2026, a fault fix, on) a creeper alive within 12 is not gone for it, also one the reach check calls stalled
            // because the run leaves it behind (CombatCommit.creeperAlive)
            java.util.Map.entry("creeper_alive_run", 1.0),
            // (22 Dec 2026, off until its smoke) a run from a witch asks again for the strike, then for the dug-in cover, once what refused
            // them at its start is gone (CombatCommit.witchRunTurns)
            java.util.Map.entry("witch_run_cover", 0.0),
            // (on since 17 Dec 2026, tested by orders of 16: salmon 3 of 3 and cod 3 of 3 home) salmon and cod are swum after under water, by day in open water, with a breath at 150 of 300 air and
            // on to other water after 3 misses (FishSwim, FishHuntTask): the walk finds no path to a fish under water (16 salmon: 8 in
            // 32 minutes)
            java.util.Map.entry("fish_swim", 1.0),
            // the swim of fish_swim after the plain squid too: 24 of them under water without a path in 10 min (realfort-lichtgrijs run 2)
            java.util.Map.entry("squid_swim", 1.0),
            // a cell kept out of the paths is a wall to the search too (MovementHelper.getMiningDurationTicks0): eight logs of a day had a
            // walk digging at the air of a zone's edge, five minutes of it in realfort-dag14anker-proef run 6
            java.util.Map.entry("avoid_wall", 1.0),
            // in lava at the last 6 hp the totem stays in the hand and the path picks no block (TotemRules.lavaHold)
            java.util.Map.entry("totem_lava_hold", 1.0),
            // (26 Dec 2026) a foe under the buddy's pillar counts for the totem while a jump brings its blow up there (TotemRules.outOfLevel)
            java.util.Map.entry("totem_jump_reach", 1.0),
            // (26 Dec 2026) the bite of a blaze this close counts for the totem as a melee mob's blow does (TotemRules.bite)
            java.util.Map.entry("totem_blaze_bite", 1.0),
            // (26 Dec 2026) the water's top in ocean_rule_top flips only two blocks under it (OceanRule.overTop)
            java.util.Map.entry("ocean_top_band", 1.0),
            // (27 Dec 2026) three times up over the water's top in three minutes: what lies under the sea is left for five minutes, or
            // until the feet are 16 under it (OceanRule.TopLatch)
            java.util.Map.entry("ocean_top_hold", 1.0),
            // (29 Nov 2026, a fix, rule 55) the sea-stuck watch counts a stand with a drop of 10 or more under its floor as one
            // over the sea, fortress brick left out (SeaStuck.overSea, CliffAvoidance.deepUnder): a bridge's tip 29 blocks over
            // an island was never "over the sea", so the walk back never came and a ghast's ball knocked the buddy off
            java.util.Map.entry("sea_stuck_deep", 1.0),
            // (30 Nov 2026, a fix) a sea-stuck walk back that starts within a block of an earlier one (ten game minutes) drops
            // the chunk the chunk search heads for, for the run, and that search ends with all its chunks (SeaStuckRepeat,
            // ChunkUnreachable, ChunkSearchTask.dropIfOutOfReach): the part path to one far chunk ended on the tip of the
            // buddy's own bridge each time, and 52 walks back in 21 minutes went nowhere; at start b6 the search had taken a
            // real fortress 140 blocks off across an open lava sea, with the fortress the rig means 264 blocks the other way
            java.util.Map.entry("sea_stuck_drop_chunk", 1.0),
            // (29 Nov 2026, a fix, rule 55) the ghast shelter's way back to the last solid ground with room reaches 64 blocks, as
            // the rim's walk back does (GhastShelterChain.groundBack): on a bridge of 40 to 52 blocks it found "no cover and no
            // solid ground within 16", stayed put in the ghast's line, and the ball knocked the buddy off
            java.util.Map.entry("ghast_shelter_trail64", 1.0),
            // (on since 2 Dec 2026: steering 215, his assignment; the smokes of 1 Dec, 6 flights home, 6 landed at the bed, none
            // failed, no death on a way back, no flight flags) the way home of an order from a stocked base by elytra: an order whose way stays
            // in the overworld packs the base's elytra and 64 rockets, the elytra kept in the bag, and with the goods got and the
            // bed fly_home_min blocks or more across (300 by default, the buddy's FlyHome), standing in the open with no monster
            // near, the chestplate is swapped for the elytra with E open, the buddy flies to the bed, and the chestplate goes
            // back on after the landing; the autopilot is held for the flight (the buddy's FlyHome, Glide.flyHome)
            java.util.Map.entry("fly_home", 1.0),
            // (off: a switched rule for a paired A/B block, 29 Nov 2026) in the nether a partial path (the goal not reached) that
            // ends over the lava sea or a drop of 10 or more, not on fortress brick, is cut back to its newest firm node, and a
            // search tier with none is passed over (AbstractNodeCostSearch.bestSoFar): the search's fallback sent the buddy
            // sneak-bridging dozens of blocks out over the sea toward a far goal, where every search then failed and a ghast's
            // ball knocked the buddy off. a full path to the goal still crosses as the search priced it
            java.util.Map.entry("partial_path_firm", 0.0),
            // (18 Dec 2026, a fix, on) a drink looks away from a block that opens or works when clicked, as a bite does (FoodChain.tryDrink,
            // LookHelper.tryAvoidingInteractable): the anchor's run 113 took its potions from the brewing stand and pressed the drink with
            // the stand in the crosshair, so each press opened the stand and no drink began: 33 presses in 3 minutes, and 24 of the
            // anti-cheat's flags of that night (Bad Packets M, each about 95 ms after a press)
            java.util.Map.entry("drink_look_away", 1.0),
            // (off: a switched rule for a paired A/B block, 18 Dec 2026) an order for a block of one nether forest (crimson or warped
            // stems, hyphae, nylium, fungus, vines, wart blocks, warped roots; shroomlight alone counts as crimson) with none in
            // view sweeps the structure cells round the portal for that forest's nylium, as the wart's fortress search does
            // (ObtainSweep.forest, its own memory), walks to the forest it saw, and only then wanders as before. the old wander
            // was Baritone's explore round the start, rings of about 250 blocks, smaller than the nether's biomes: a forest 460
            // blocks off was found by chance
            java.util.Map.entry("forest_sweep", 0.0),
            // (18 Dec 2026, a fix, on; read by the buddy, Alto.pack) the pack takes from the base what the order's own recipe tree
            // takes from it, once every container is looked into (BasePack.forOrder): the buddy's planner plays the order out with
            // the bag as packed and the base as read, and its takes become lines, each the count the recipe needs. A warped
            // hanging sign order stripped its stems in the nether, then walked home for the chains' iron and ran out of time at the
            // base's chest
            java.util.Map.entry("pack_order_makings", 1.0),
            // (18 Dec 2026, a fault fix) on a walk home the planks and logs in the bag, above what the order keeps, are blocks to
            // place after the rest, and with fewer blocks than the climb left may take the logs are cut into planks first
            // (HomeWalkTask, InventoryBehavior.movementThrowaways). a buddy with 14 logs in the bag went looking for stone, dug
            // its own pillar for it and was stranded on a 1x1 perch with no block to place
            java.util.Map.entry("home_climb_wood", 1.0),
            // (20 Dec 2026, on: an A/B block from caves 600 blocks off, home sooner in 12 of 13 pairs, 5.5 minutes by the median, less
            // than a fifth of the damage, nobody dead) a walk home of 200 blocks or more, and four times the depth, that begins in the caves
            // climbs to the open sky first, then walks or flies (HomeWalkTask, HomeClimb.surfaceFirst, SurfaceClimbTask). far from
            // the bed the path's goal is its column, so a walk begun in a cave stayed there all the way, at a third of the speed
            java.util.Map.entry("home_surface_first", 1.0),
            // (20 Dec 2026, a fault fix) the walk back along the way in (TrailBackTask: way_out_trail, pickless_way_out, rim_trail_back)
            // gives a cell up 15 s after the feet last came nearer it, not 15 s after it set out for it
            java.util.Map.entry("trail_near_clock", 1.0),
            // (on since 21 Dec 2026: realfort-nachtportaal, orders begun early in the night on a server that keeps its night, alive in
            // the nether within 4 game minutes 12 of 13 against 0, z 3.46 against 2.45, nobody dead; read by the buddy,
            // Obtain.portalWalkGoes) the last walk to the base's own standing portal, within 48 blocks of the bed, in 15 armour and 16
            // health with no foe at it and no phantoms due, does not wait for the morning (night_route_m34's wait)
            java.util.Map.entry("portal_walk_night", 1.0),
            // (on since 21 Dec 2026: the player's word, a totem of undying along on a nether order when the base holds one; read by the
            // buddy too, Alto.pack packs it for such an order and the costly switch "totems" can keep it home) TotemHand: a totem in
            // the bag goes into the main hand in a run at 10 hp or less and holds it while the next tick or blow kills. The smokes
            // over three wither skeletons at 2 hp: 21 pops, alive a minute later after 18; 8 ordinary orders with a totem in the
            // base, 7 home and no hand that flipped. With no totem in the bag it does nothing
            java.util.Map.entry(TotemRules.SWITCH, 1.0));

    private static Path file;
    private static Properties props = new Properties();
    private static long fileTime = Long.MIN_VALUE;
    private static long lookedAt;

    private Tuning() {
    }

    public static synchronized double get(String key, double fallback) {
        long now = System.currentTimeMillis();
        if (now - lookedAt > 1000) {
            lookedAt = now;
            Path f = file();
            long t;
            try {
                t = f != null && Files.exists(f) ? Files.getLastModifiedTime(f).toMillis() : 0;
            } catch (Exception e) {
                t = 0;
            }
            if (t != fileTime) {
                fileTime = t;
                Properties p = new Properties();
                if (t != 0) {
                    try (var in = Files.newInputStream(f)) {
                        p.load(in);
                    } catch (Exception ignored) {
                        // a file being written: the next look reads it
                        fileTime = Long.MIN_VALUE;
                    }
                }
                props = p;
                if (!p.isEmpty()) adris.altoclef.Debug.logInternal("tuning: " + p);
            }
        }
        String v = props.getProperty(key);
        double base = DEFAULTS.getOrDefault(key, fallback);
        if (v == null) return base;
        try {
            return Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return base;
        }
    }

    // a key read from the file as it is now, not as it was up to a second ago: for what is read once at an order's start
    // (fresh_run, RunMemory), where the rig writes the file just before the order. the rig replaces the file whole, so no
    // half-written file is read
    public static synchronized double now(String key, double fallback) {
        lookedAt = 0;
        fileTime = Long.MIN_VALUE;
        return get(key, fallback);
    }

    // tuning.properties in the game directory (the system property buddy.tuning first, for tests); null before the game is up
    private static Path file() {
        String prop = System.getProperty("buddy.tuning");
        // (followed when a test points it at another file: each test of a class may have its own)
        if (prop != null && (file == null || !file.toString().equals(prop))) return file = Path.of(prop);
        if (file != null) return file;
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null && mc.gameDirectory != null) file = mc.gameDirectory.toPath().resolve("tuning.properties");
        } catch (Throwable ignored) {
            // no game (a unit test): the defaults
        }
        return file;
    }

    // every key in force now, the defaults and what the file sets, sorted (the snapshots' header, Snapshots)
    public static synchronized java.util.Map<String, String> all() {
        get("", 0);
        java.util.Map<String, String> out = new java.util.TreeMap<>();
        for (var e : DEFAULTS.entrySet()) out.put(e.getKey(), String.valueOf(e.getValue()));
        for (String k : props.stringPropertyNames()) out.put(k, props.getProperty(k));
        return out;
    }
}
