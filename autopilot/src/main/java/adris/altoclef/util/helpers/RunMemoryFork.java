package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask;
import adris.altoclef.tasks.container.AsyncSmelting;
import adris.altoclef.tasks.container.BrewFireResistanceTask;
import adris.altoclef.tasks.resources.CollectBlazeRodsTask;
import adris.altoclef.tasks.resources.ObtainSweep;
import baritone.Baritone;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.LinkedHashMap;
import java.util.Map;

// the fork's memories that outlive an order (RunMemory), and the measure line's numbers beyond their sizes. the lambdas
// load nothing until a measure or a clear asks
final class RunMemoryFork {
    private static final String P = "adris.altoclef.";

    private RunMemoryFork() {
    }

    private static AltoClef mod() {
        AltoClef mod = AltoClef.getInstance();
        if (mod == null || !AltoClef.inGame()) {
            throw new IllegalStateException("no world");
        }
        return mod;
    }

    static void register() {
        // what the trackers know (the size: block positions, every dimension; the clear takes the entity and container
        // memories too). the chunk tracker stays: what it knows is loaded now
        RunMemory.register("trackers", () -> mod().getBlockTracker().knownCount(), () -> mod().getTrackerManager().forgetRun());
        // the portal last used and the last dry land, per dimension
        RunMemory.register("portals_and_dry_land", () -> mod().getMiscBlockTracker().size(), () -> mod().getMiscBlockTracker().reset());
        // the chunks known as land or water; what is loaded now is looked at again at once
        RunMemory.register("land_chunks", () -> mod().getLandMemory().size(), () -> {
            mod().getLandMemory().reset();
            mod().getLandMemory().sweep();
        });
        // every ban and strike, the timed ones too
        RunMemory.register("bans", () -> mod().getBans().count(), () -> mod().getBans().clearRun("a fresh run"));
        // Baritone's cached world of this server, in RAM and its region files (the size: the files)
        RunMemory.register("baritone_cache", () -> mod().getClientBaritone().getWorldProvider().cachedRegionFiles(),
                () -> mod().getClientBaritone().getWorldProvider().forgetServerCache(),
                "baritone.cache.WorldProvider#worldCache");
        RunMemory.register("brew_stand", () -> BrewFireResistanceTask.remembered(), () -> BrewFireResistanceTask.forgetRun(),
                P + "tasks.container.BrewFireResistanceTask#_stand", P + "tasks.container.BrewFireResistanceTask#_standDim",
                P + "tasks.container.BrewFireResistanceTask#_standStage", P + "tasks.container.BrewFireResistanceTask#_standFuel",
                P + "tasks.container.BrewFireResistanceTask#_boxStand");
        // (spawner_keep) the blaze spawner the rods came from
        RunMemory.register("rod_spawner", () -> CollectBlazeRodsTask.rodSpawnerKept(), () -> CollectBlazeRodsTask.forgetRodSpawner(),
                P + "tasks.resources.CollectBlazeRodsTask#_rodSpawner");
        // (camp_stall) the spawners dropped once for a far walk to their camp
        RunMemory.register("camp_far_dropped", () -> CollectBlazeRodsTask.campFarDropped(), () -> CollectBlazeRodsTask.forgetCampFarDropped(),
                P + "tasks.resources.CollectBlazeRodsTask#_campFarDropped");
        // (portal_passed_try) the way home's try at a passed-over portal, and the portals it gave up
        RunMemory.register("passed_portal_try", () -> PassedPortalTry.size(), () -> PassedPortalTry.forget(),
                P + "util.helpers.PassedPortalTry#_for", P + "util.helpers.PassedPortalTry#_startedAt", P + "util.helpers.PassedPortalTry#_lastTick",
                P + "util.helpers.PassedPortalTry#_best", P + "util.helpers.PassedPortalTry#_bestAt", P + "util.helpers.PassedPortalTry#_givenUp",
                P + "util.helpers.PassedPortalTry#_retreatAt", P + "util.helpers.PassedPortalTry#_trailAt");
        // (base_own_cells, order_end_places) the buddy's own cells in the base's box, kept while the box stays the same
        RunMemory.register("base_guard_cells", () -> BaseGuard.cellsKept(), () -> BaseGuard.forgetCells(),
                P + "util.helpers.BaseGuard#_own", P + "util.helpers.BaseGuard#_placed");
        // what the poke mine learned: its run, dug and shown cells and the ores whose face it showed
        RunMemory.register("poke_mine", () -> adris.altoclef.tasks.movement.PokeMineTask.kept(),
                () -> adris.altoclef.tasks.movement.PokeMineTask.forgetRun(), P + "tasks.movement.PokeMineTask#MEM");
        // the stone pits and dry spots tried, the log climb and the trees given up in a row
        String collect = P + "tasks.resources.MineAndCollectTask$MineOrCollectTask#";
        RunMemory.register("collect_memory", () -> adris.altoclef.tasks.resources.MineAndCollectTask.collectMemoryKept(),
                () -> adris.altoclef.tasks.resources.MineAndCollectTask.forgetCollectMemory(),
                collect + "PITS", collect + "DRY_TRIED", collect + "pitEndAt", collect + "pitWorld", collect + "climbSince", collect + "climbY",
                collect + "climbTask", collect + "climbTrail", collect + "climbOffUntil", collect + "treesRow", collect + "rowLogs");
        // (wet_wall_ban) the ticks a foe stood behind a block with water by it
        RunMemory.register("wet_walls", () -> adris.altoclef.tasks.entity.AbstractDoToEntityTask.wetWallsKept(),
                () -> adris.altoclef.tasks.entity.AbstractDoToEntityTask.clearWetWalls(), P + "tasks.entity.AbstractDoToEntityTask#WET_WALLS");
        RunMemory.register("edge_waits", () -> adris.altoclef.tasks.entity.AbstractDoToEntityTask.edgeWaitsKept(),
                () -> adris.altoclef.tasks.entity.AbstractDoToEntityTask.clearEdgeWaits(), P + "tasks.entity.AbstractDoToEntityTask#EDGE_WAITS");
        // (blaze_above_hold) the no-path bans on blazes above, the quiet clock, the hold and the rods last counted
        RunMemory.register("blaze_above_hold", () -> BlazeAboveHold.kept(), () -> BlazeAboveHold.clear(),
                P + "util.helpers.BlazeAboveHold#bans", P + "util.helpers.BlazeAboveHold#quietSince", P + "util.helpers.BlazeAboveHold#until",
                P + "util.helpers.BlazeAboveHold#noSpawner", P + "util.helpers.BlazeAboveHold#rods");
        // (camp_walk_hold) the no-path bans on the way to a camp, the quiet clock, the hold with its best and stall, the rods last counted
        RunMemory.register("camp_walk_hold", () -> CampWalkHold.kept(), () -> CampWalkHold.clear(),
                P + "util.helpers.CampWalkHold#bans", P + "util.helpers.CampWalkHold#quietSince", P + "util.helpers.CampWalkHold#lastWalk",
                P + "util.helpers.CampWalkHold#holding", P + "util.helpers.CampWalkHold#best", P + "util.helpers.CampWalkHold#stall",
                P + "util.helpers.CampWalkHold#rods", P + "util.helpers.CampWalkHold#lastTurn",
                P + "util.helpers.CampWalkHold#idle", P + "util.helpers.CampWalkHold#vain");
        // (slime_post) where slimes were seen below y 40
        RunMemory.register("slime_posts", () -> SlimePost.size(), () -> SlimePost.forget(), P + "util.helpers.SlimePost#SEEN");
        // (nap_once) the night lain down in, no bed again that night
        RunMemory.register("night_nap", () -> adris.altoclef.tasks.speedrun.gamer.NightSleep.Budget.nappedKept(),
                () -> adris.altoclef.tasks.speedrun.gamer.NightSleep.Budget.forgetNapped(),
                P + "tasks.speedrun.gamer.NightSleep$Budget#nappedNight");
        // the game tick and the hurt time the rim replan last answered
        RunMemory.register("rim_hurt", () -> adris.altoclef.control.RimHurtReplan.kept(), () -> adris.altoclef.control.RimHurtReplan.forget(),
                P + "control.RimHurtReplan#firedAt", P + "control.RimHurtReplan#firedHurt");
        // (gold_guard_shared) the gold ore kept out of Baritone's breaking while a piglin is near
        RunMemory.register("trade_gold_guard", () -> adris.altoclef.tasks.resources.FireResTrade.goldGuardKept(),
                () -> adris.altoclef.tasks.resources.FireResTrade.forgetGoldGuard(),
                P + "tasks.resources.TradeGold#GUARDING", P + "tasks.resources.TradeGold#GUARD_HOLD");
        // (camp_takeback) the spawners dropped for the run, and their take-backs
        RunMemory.register("camp_run_dropped", () -> CollectBlazeRodsTask.campRunDropped(), () -> CollectBlazeRodsTask.forgetCampRunDropped(),
                P + "tasks.resources.CollectBlazeRodsTask#_campRunDropped", P + "tasks.resources.CollectBlazeRodsTask#_campTakenBack",
                P + "tasks.resources.CollectBlazeRodsTask#_campShortDropped", P + "tasks.resources.CollectBlazeRodsTask#_campDroppedWalked",
                P + "tasks.resources.CollectBlazeRodsTask#_campOldTip", P + "tasks.resources.CollectBlazeRodsTask#_campSideTaken",
                P + "tasks.resources.CollectBlazeRodsTask#_campReached", P + "tasks.resources.CollectBlazeRodsTask#_campRodsAt",
                P + "tasks.resources.CollectBlazeRodsTask#_campLastTaken", P + "tasks.resources.CollectBlazeRodsTask#_campWayJudged");
        // (sea_stuck_drop_chunk) the chunks a repeated sea-stuck walk back dropped from the chunk searches
        RunMemory.register("chunk_unreachable", () -> ChunkUnreachable.size(), () -> ChunkUnreachable.forget(),
                P + "util.helpers.ChunkUnreachable#_chunks");
        // (container_given_up_skip) the containers whose open was given up lately: the base's chests are the same cells next run
        RunMemory.register("container_skip", () -> ContainerSkip.size(), () -> ContainerSkip.forget(),
                P + "util.helpers.ContainerSkip#COUNTS");
        // (container_menu_match) the aims that opened another container's menu, and the last aim given out
        RunMemory.register("container_wrong_aim", () -> adris.altoclef.tasks.ClearAim.wrongSize(), () -> adris.altoclef.tasks.ClearAim.forgetWrong(),
                P + "tasks.ClearAim#WRONG", P + "tasks.ClearAim#WRONG_STOCK", P + "tasks.ClearAim#_lastAimFor", P + "tasks.ClearAim#_lastAimPoint");
        // the order's mine state in BranchMineTask's static fields, and the spots any mine gave its depth up at
        RunMemory.register("mine_order", () -> adris.altoclef.tasks.movement.BranchMineTask.orderStateKept(),
                () -> adris.altoclef.tasks.movement.BranchMineTask.forgetOrderState(),
                P + "tasks.movement.BranchMineTask#surfaceOffUntil", P + "tasks.movement.BranchMineTask#deepBegunAt",
                P + "tasks.movement.BranchMineTask#deepOpen", P + "tasks.movement.BranchMineTask#fallbackAt",
                P + "tasks.movement.BranchMineTask#fallbackDx", P + "tasks.movement.BranchMineTask#fallbackDz",
                P + "tasks.movement.BranchMineTask#SHARED_PLACE", P + "tasks.movement.BranchMineTask#SHARED_FIRES",
                P + "tasks.movement.BranchMineTask#sharedDim");
        RunMemory.register("mine_leave", () -> MineLeave.GIVEN_UP.size(), () -> MineLeave.GIVEN_UP.clear(),
                P + "util.helpers.MineLeave#GIVEN_UP");
        // (way_out_trail) the way walked in the nether since the portal
        // (last_sea_cross) the last way over the sea to the portal under way, and the tip it began from
        RunMemory.register("last_cross", () -> LastCross.size(), () -> LastCross.forget(),
                P + "util.helpers.LastCross#crossing", P + "util.helpers.LastCross#dropping", P + "util.helpers.LastCross#portal", P + "util.helpers.LastCross#tip",
                P + "util.helpers.LastCross#since", P + "util.helpers.LastCross#nearAt", P + "util.helpers.LastCross#best");
        RunMemory.register("way_out", () -> WayOut.size(), () -> WayOut.forget(),
                P + "util.helpers.WayOut#POINTS", P + "util.helpers.WayOut#inNether", P + "util.helpers.WayOut#homeward");
        // (portal_passed_skip) the portals the way out passed over
        RunMemory.register("portals_passed", () -> adris.altoclef.tasks.movement.EnterNetherPortalTask.passedCount(),
                () -> adris.altoclef.tasks.movement.EnterNetherPortalTask.forgetPassed(),
                P + "tasks.movement.EnterNetherPortalTask#PASSED", P + "tasks.movement.EnterNetherPortalTask#PASSED_CELLS");
        // (portal_relight) the portals of this run found out with their frame standing, and the light under way
        RunMemory.register("portal_relight", () -> PortalRelight.remembered(), () -> PortalRelight.forget(),
                P + "util.helpers.PortalRelight#DARK", P + "util.helpers.PortalRelight#lighting");
        RunMemory.register("portal_frame", () -> ConstructNetherPortalObsidianTask.remembered(), () -> ConstructNetherPortalObsidianTask.forgetRun(),
                P + "tasks.construction.compound.ConstructNetherPortalObsidianTask#_lastOrigin",
                P + "tasks.construction.compound.ConstructNetherPortalObsidianTask#_lastDimension",
                P + "tasks.construction.compound.ConstructNetherPortalObsidianTask#_lastCount",
                P + "tasks.construction.compound.ConstructNetherPortalObsidianTask#DROPPED");
        RunMemory.register("land_steers", () -> LandFinder.steersKept(), () -> LandFinder.forgetSteers(),
                P + "util.helpers.LandFinder#STEERS", P + "util.helpers.LandFinder#_steerAt");
        // a branch mine's level, left in Baritone's setting by BranchMineTask
        RunMemory.register("legit_mine_y", () -> Baritone.settings().legitMineYLevel.value.equals(Baritone.settings().legitMineYLevel.defaultValue) ? 0 : 1,
                () -> Baritone.settings().legitMineYLevel.reset());
        RunMemory.register("route", () -> RouteRules.remembered(), () -> RouteRules.reset(),
                P + "util.helpers.RouteRules#AWAY_ZONES", P + "util.helpers.RouteRules#exitBegun",
                P + "util.helpers.RouteRules#exitGaveUp", P + "util.helpers.RouteRules#outSaid");
        // the route's no-brew line of this run, kept past a new order (route_nobrew_keep)
        RunMemory.register("route_no_brew", () -> RouteRules.noBrewRemembered(), () -> RouteRules.forgetNoBrew(),
                P + "util.helpers.RouteRules#noBrewRun");
        // the fortress sweep's memory, in RAM and its files beside #gamer's
        RunMemory.register("obtain_sweep", () -> ObtainSweep.remembered(mod()), () -> {
            try {
                ObtainSweep.forgetRun(mod());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, P + "tasks.resources.ObtainSweep#BY_WORLD");
        RunMemory.register("seen_filter", () -> SeenFilter.remembered(), () -> SeenFilter.reset(),
                P + "util.helpers.SeenFilter#MEMO", P + "util.helpers.SeenFilter#MISSES", P + "util.helpers.SeenFilter#BUDGET",
                P + "util.helpers.SeenFilter#memoLevel");
        RunMemory.register("stations_plain", () -> StationHook.plainBook().size(), () -> StationHook.clearPlain(),
                P + "util.helpers.StationHook#plain");
        RunMemory.register("placed_by_us", () -> PlacedByUs.GLOBAL.size(), () -> PlacedByUs.GLOBAL.clear(),
                P + "util.helpers.PlacedByUs#GLOBAL");
        // the furnace jobs loaded and the smelt's batch
        RunMemory.register("smelting", () -> AsyncSmelting.remembered(), () -> AsyncSmelting.clear(),
                P + "tasks.container.AsyncSmelting#LOADED", P + "tasks.container.AsyncSmelting#jobs",
                P + "tasks.container.AsyncSmelting#ours", P + "tasks.container.AsyncSmelting#lastWork",
                P + "tasks.container.SmeltSplit#current", P + "tasks.container.SmeltSplit#site",
                P + "tasks.container.SmeltSplit#fuelGaveUpFor");
        RunMemory.register("death_stash", () -> DeathStash.remembered(), () -> DeathStash.clear(),
                P + "util.helpers.DeathStash#pending");
        // a branch mine's tunnel of its own and baritone's mine's stops for no path, kept over a mine made anew (mine_own_keep,
        // mine_no_path_tunnel)
        RunMemory.register("own_tunnel", () -> OwnTunnel.KEPT.size(), () -> OwnTunnel.KEPT.clear(),
                P + "util.helpers.OwnTunnel#KEPT");
        // (warden_spot) where wardens were seen
        RunMemory.register("warden_spot", () -> WardenSpot.size(), () -> WardenSpot.clear(), P + "util.helpers.WardenSpot#SPOTS",
                P + "util.helpers.WardenSpot#HELD", P + "util.helpers.WardenSpot#_oreSaid");
        // (nest_known) the bee nests sheared, whose bees know flowers, those let go and those seen full
        RunMemory.register("nests_sheared", () -> BeeNest.shearedNests().size() + BeeNest.fullNests().size(), () -> BeeNest.forgetAll(),
                P + "util.helpers.BeeNest#SHEARED", P + "util.helpers.BeeNest#LET_GO",
                P + "util.helpers.BeeNest#FULL", P + "util.helpers.BeeNest#LOOKED");
        // (base_give_back) what the order took out of the base's containers
        RunMemory.register("base_taken", () -> adris.altoclef.tasks.container.GiveBackTask.kept(),
                () -> adris.altoclef.tasks.container.GiveBackTask.forget(), P + "tasks.container.GiveBackTask#TAKEN");
        // how long the light gray dye's order has looked for a flower
        RunMemory.register("dye_search_clock", () -> adris.altoclef.tasks.resources.CollectLightGrayDyeTask.clockKept(),
                () -> adris.altoclef.tasks.resources.CollectLightGrayDyeTask.forgetClock(), P + "tasks.resources.CollectLightGrayDyeTask#CLOCK");
    }

    // the measure line beyond the sizes: positions known per block (every dimension), the farthest wart known in this
    // dimension (blocks, -1 none), Baritone's regions in RAM and region files on disk of this server. empty with no world
    static Map<String, Object> measure() {
        Map<String, Object> out = new LinkedHashMap<>();
        AltoClef mod = AltoClef.getInstance();
        if (mod == null || !AltoClef.inGame() || mod.getPlayer() == null) {
            return out;
        }
        Map<String, Integer> positions = new LinkedHashMap<>();
        for (Block b : new Block[]{Blocks.NETHER_WART, Blocks.SPAWNER, Blocks.NETHER_PORTAL, Blocks.CHEST, Blocks.BREWING_STAND,
                Blocks.OBSIDIAN, Blocks.CRAFTING_TABLE, Blocks.FURNACE}) {
            positions.put(BuiltInRegistries.BLOCK.getKey(b).getPath(), mod.getBlockTracker().knownCount(b));
        }
        out.put("positions", positions);
        out.put("wart_farthest", Math.round(mod.getBlockTracker().farthestKnown(mod.getPlayer().position(), Blocks.NETHER_WART)));
        out.put("regions_ram", mod.getClientBaritone().getWorldProvider().cachedRegionsInRam());
        out.put("region_files", mod.getClientBaritone().getWorldProvider().cachedRegionFiles());
        return out;
    }
}
