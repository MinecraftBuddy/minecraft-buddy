package baritone.pathing.calc;

import adris.altoclef.util.baritone.GoalCommittedRun;
import adris.altoclef.util.baritone.GoalRunAwayFromCrowd;
import adris.altoclef.util.helpers.CrowdRepulsion;
import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.MobThreat;
import adris.altoclef.util.helpers.RiskField;
import adris.altoclef.util.helpers.RunKeepAhead;
import adris.altoclef.util.helpers.Tuning;
import adris.altoclef.util.snapshot.SnapshotFrame;
import adris.altoclef.util.snapshot.SnapshotWriter;
import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.calc.IPath;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.RiskCost;
import baritone.utils.BlockStateInterface;
import baritone.utils.ToolSet;
import baritone.utils.pathing.BetterWorldBorder;
import baritone.utils.pathing.Favoring;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.Assume;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

// the starts of real runs from two or more wither skeletons, each searched once per weight of run_melee_hp on the ground it was on: the
// same start, blocks and mobs, so the weights are compared pairwise. a count, no assertion: it writes build/runmelee.txt. the starts are
// read from runstarts/runstarts.jsonl.gz among the test resources (recordings, not in the repository); without it the test is skipped.
// the recorded box ends 18 blocks off, so the run asked here is shorter (FAR, CROWD) than the 24 and 17 of the game
public class WitherRunReplayTest {
    private static final double[] WEIGHTS = {0, 1, 2};
    private static final double FAR = 14, CROWD = 12;
    // a wither skeleton's blow as it lands in the buddy's armour, a skeleton's walk (blocks a tick), its reach
    private static final double BLOW = 2.7, WALK = 0.2, REACH = 2.1;

    private record Mob(String kind, int id, double x, double y, double z) {}

    private record Result(double forecast, int blows, int cells, double ticks, BetterBlockPos end, List<BetterBlockPos> path) {}

    private static final class Box extends BlockStateInterface {
        private final int ox, oy, oz, sx, sy, sz;
        private final int[] cells, below;
        private final BlockState[] palette;

        Box(JsonObject b, BlockState[] palette) {
            super(new BetterWorldBorder(new WorldBorder()), -64, 384);
            JsonArray o = b.getAsJsonArray("o"), s = b.getAsJsonArray("s");
            ox = o.get(0).getAsInt();
            oy = o.get(1).getAsInt();
            oz = o.get(2).getAsInt();
            sx = s.get(0).getAsInt();
            sy = s.get(1).getAsInt();
            sz = s.get(2).getAsInt();
            cells = SnapshotWriter.unruns(b.get("cells").getAsString(), sx * sy * sz);
            below = SnapshotWriter.unruns(b.get("below").getAsString(), sx * sz);
            this.palette = palette;
        }

        @Override
        protected BlockState getUncached(int x, int shifted, int z) {
            int y = shifted - 64;
            int dx = x - ox, dy = y - oy, dz = z - oz;
            // beside the box nobody looked: no way through
            if (dx < 0 || dx >= sx || dz < 0 || dz >= sz) return Blocks.BEDROCK.defaultBlockState();
            if (dy >= sy) return Blocks.AIR.defaultBlockState();
            if (dy >= 0) return palette[cells[(dy * sz + dz) * sx + dx]];
            int b = below[dz * sx + dx];
            if (b == SnapshotFrame.NONE_BELOW) return Blocks.AIR.defaultBlockState();
            if (b == 0 || -dy > b >>> 16) return Blocks.BEDROCK.defaultBlockState();
            return -dy == b >>> 16 ? palette[b & 0xFFFF] : Blocks.AIR.defaultBlockState();
        }

        @Override
        public boolean isLoaded(int x, int z) {
            return true;
        }

        @Override
        public boolean worldContainsLoadedChunk(int x, int z) {
            return true;
        }
    }

    private static final class Ctx extends CalculationContext {
        Ctx(BlockStateInterface bsi) {
            super(null, true, null, null, bsi, new ToolSet(null) {
                @Override
                public double getStrVsBlock(BlockState state) {
                    float hardness = state.getBlock().defaultDestroyTime();
                    return hardness < 0 ? -1 : hardness == 0 ? 1 : 8.0 / (hardness * 30);
                }
            }, false, false, true, 0, 1.0f, 20.0, false);
        }
    }

    private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String value) {
        return p.getValue(value).map(v -> s.setValue(p, v)).orElse(s);
    }

    private static BlockState state(JsonObject e) {
        String id = e.get("id").getAsString();
        if (id.equals("unloaded")) return Blocks.BEDROCK.defaultBlockState();
        Block b = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
        BlockState s = b.defaultBlockState();
        if (e.has("p")) {
            for (String kv : e.get("p").getAsString().split(",")) {
                int eq = kv.indexOf('=');
                if (eq < 0) continue;
                Property<?> p = b.getStateDefinition().getProperty(kv.substring(0, eq).trim());
                if (p != null) s = with(s, p, kv.substring(eq + 1).trim());
            }
        }
        return s;
    }

    private static Result search(double weight, Box box, BetterBlockPos start, double sx, double sz, List<Mob> mobs) throws Exception {
        Files.writeString(Path.of(System.getProperty("buddy.tuning")), "risk_mobs=0\nrisk_flee=0\nrun_melee_hp=" + weight + "\n");
        Tuning.now("run_melee_hp", 0);
        RiskField.clear(0);
        List<RiskField.Source> field = new ArrayList<>();
        List<Mob> near = new ArrayList<>();
        for (Mob m : mobs) {
            MobThreat row = MobThreat.of(m.kind(), 1);
            if (row == null) continue;
            field.add(new RiskField.Source(m.id(), row, m.x(), m.y(), m.z(), 1, row.hit() > 0 ? BLOW / row.hit() : 1, true));
            if (row.melee() > 0 && Math.sqrt(sq(m.x() - sx) + sq(m.y() - start.y) + sq(m.z() - sz)) <= 12) near.add(m);
        }
        RiskField.offer(1, null, false, field);
        double[] x = near.stream().mapToDouble(Mob::x).toArray(), y = near.stream().mapToDouble(Mob::y).toArray(), z = near.stream().mapToDouble(Mob::z).toArray();
        double[] w = new double[x.length];
        java.util.Arrays.fill(w, 1);
        var chase = RunKeepAhead.chase(x, y, z, 3);
        var goal = new GoalCommittedRun(sx, sz, FAR, CROWD, List::of, () -> CliffAvoidance.of(box), true, null, () -> chase);
        goal.refresh();
        Field crowd = GoalRunAwayFromCrowd.class.getDeclaredField("_crowd");
        crowd.setAccessible(true);
        crowd.set(goal, new CrowdRepulsion.Crowd(x, y, z, w));
        Ctx ctx = new Ctx(box);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, goal, new Favoring(null, ctx), ctx);
        Optional<IPath> p;
        try {
            ctx.claimSearchCaches();
            p = pf.calculate0(3000, 3000);
        } finally {
            ctx.releaseSearchCaches();
        }
        if (p.isEmpty() || !goal.isInGoal(p.get().getDest().x, p.get().getDest().y, p.get().getDest().z)) return null;
        IPath path = p.get().postProcess();
        RiskCost.Search risk = pf.risk();
        double hp = 0, arrival = 0;
        // the mobs walk straight at us (walls not asked, the same for each weight) and strike once a second within reach
        double[][] at = new double[near.size()][];
        double[] next = new double[near.size()];
        for (int i = 0; i < at.length; i++) at[i] = new double[]{near.get(i).x(), near.get(i).y(), near.get(i).z()};
        int blows = 0;
        BetterBlockPos from = path.positions().get(0);
        for (int i = 0; i < path.movements().size(); i++) {
            double cost = path.movements().get(i).getCost();
            BetterBlockPos to = path.positions().get(i + 1);
            int steps = Math.max(1, (int) Math.round(Math.min(cost, 60)));
            for (int t = 1; t <= steps; t++) {
                double f = t / (double) steps, bx = from.x + 0.5 + (to.x - from.x) * f, by = from.y + (to.y - from.y) * f, bz = from.z + 0.5 + (to.z - from.z) * f;
                for (int m = 0; m < at.length; m++) {
                    double dx = bx - at[m][0], dz = bz - at[m][2], d = Math.hypot(dx, dz);
                    if (d > 0.8) {
                        at[m][0] += dx / d * WALK;
                        at[m][2] += dz / d * WALK;
                    }
                    if (d < REACH && Math.abs(by - at[m][1]) < 3 && arrival + t >= next[m]) {
                        blows++;
                        next[m] = arrival + t + 20;
                    }
                }
            }
            arrival += cost;
            hp += RiskCost.mobHp(risk, to.x, to.y, to.z, cost, arrival);
            from = to;
        }
        return new Result(hp, blows, path.positions().size(), arrival, path.getDest(), path.positions());
    }

    private static double sq(double v) {
        return v * v;
    }

    @Test
    public void theWeightsOnTheGroundOfRealRuns() throws Exception {
        InputStream in = WitherRunReplayTest.class.getResourceAsStream("/runstarts/runstarts.jsonl.gz");
        Assume.assumeTrue("no run starts to replay", in != null);
        ItemFixture.boot();
        Settings settings = null;
        try {
            settings = BaritoneAPI.getSettings();
        } catch (Throwable t) {
            Assume.assumeNoException("needs the shadow BaritoneAPI from the bench harness", t);
        }
        boolean potions = settings.considerPotionEffects.value;
        settings.considerPotionEffects.value = false;
        String was = System.getProperty("buddy.tuning");
        Path tuning = Files.createTempFile("tuning", ".properties");
        System.setProperty("buddy.tuning", tuning.toString());
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8))) {
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                JsonObject o = JsonParser.parseString(l).getAsJsonObject();
                JsonArray pal = o.getAsJsonArray("palette"), me = o.getAsJsonArray("me");
                BlockState[] palette = new BlockState[pal.size()];
                for (int i = 0; i < palette.length; i++) palette[i] = state(pal.get(i).getAsJsonObject());
                Box box = new Box(o.getAsJsonObject("blocks"), palette);
                List<Mob> mobs = new ArrayList<>();
                for (JsonElement el : o.getAsJsonArray("ents")) {
                    JsonObject e = el.getAsJsonObject();
                    JsonArray p = e.getAsJsonArray("p");
                    mobs.add(new Mob(e.get("k").getAsString(), e.get("id").getAsInt(), p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble()));
                }
                double x = me.get(0).getAsDouble(), y = me.get(1).getAsDouble(), z = me.get(2).getAsDouble();
                BetterBlockPos start = new BetterBlockPos((int) Math.floor(x), (int) Math.floor(y + 0.1), (int) Math.floor(z));
                out.append(o.get("name").getAsString()).append(" lost ").append(o.get("lost").getAsDouble());
                Result base = null;
                for (double w : WEIGHTS) {
                    Result q;
                    try {
                        q = search(w, box, start, x, z, mobs);
                    } catch (RuntimeException e) {
                        out.append(" | w").append(w).append(" error ").append(e);
                        continue;
                    }
                    if (q == null) {
                        out.append(" | w").append(w).append(" none");
                        continue;
                    }
                    if (w == 0) base = q;
                    out.append(String.format(java.util.Locale.ROOT, " | w%.0f hp %.2f blows %d cells %d ticks %.0f end %d,%d,%d%s", w, q.forecast(), q.blows(), q.cells(), q.ticks(),
                            q.end().x, q.end().y, q.end().z, base == null || base.path().equals(q.path()) ? "" : " other"));
                }
                out.append('\n');
            }
        } finally {
            Files.createDirectories(Path.of("build"));
            Files.writeString(Path.of("build/runmelee.txt"), out.toString());
            settings.considerPotionEffects.value = potions;
            Files.writeString(tuning, "");
            Tuning.now("run_melee_hp", 0);
            Files.deleteIfExists(tuning);
            if (was == null) System.clearProperty("buddy.tuning");
            else System.setProperty("buddy.tuning", was);
            RiskField.clear(0);
        }
    }
}
