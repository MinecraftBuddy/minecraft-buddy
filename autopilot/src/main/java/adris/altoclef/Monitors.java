package adris.altoclef;

import adris.altoclef.tasks.speedrun.gamer.GamerTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskChain;
import adris.altoclef.trace.CursorWatch;
import adris.altoclef.trace.DebugCollapse;
import adris.altoclef.trace.EntryLatch;
import adris.altoclef.trace.FallTrace;
import adris.altoclef.trace.Lines;
import adris.altoclef.trace.MonitorErrors;
import adris.altoclef.trace.StandWatch;
import adris.altoclef.trace.Trace;
import adris.altoclef.trace.Vitals;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.Baritone;
import baritone.api.utils.DebugTap;
import baritone.api.pathing.goals.Goal;
import baritone.pathing.movement.Movement;
import baritone.pathing.movement.movements.MovementTraverse;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

// the things the log keeps an eye on that no task owns: a line of vitals every few seconds while we drive, an item that
// has been on the cursor for too long, and the feet standing still on a live path. all of them only ever flag, nothing
// here touches the bot. every tick is a few compares, the reading and formatting happen when a line is due
public final class Monitors {

    // 5 s of ticks
    private static final int VITALS_EVERY = 100;
    // 1 s of ticks
    private static final int CURSOR_EVERY = 20;

    private int vitalsTicks;
    private int cursorTicks;
    private final CursorWatch cursorWatch = new CursorWatch();
    private final StandWatch standWatch = new StandWatch();
    // 40 ticks out of the lava before the next dip gets its own line
    private final EntryLatch lavaLatch = new EntryLatch(40);
    // the last 60 ticks of motion, dumped when a nether fall gets long or we land in lava
    private final FallTrace fallTrace = new FallTrace();
    private final BlockPos.MutableBlockPos underFeet = new BlockPos.MutableBlockPos();
    private int lastHurtTime;
    // (steering 243, 16 Dec 2026) the knock probe: a hit by a mob, then the three ticks after it in one line. Vulcan's Velocity A
    // flags a ground knock with no rise on the two ticks after it (75 runs since 10 Dec, the most frequent check); the client sets
    // no motion of its own there, so what stops the rise is read here: the room above the head, the rise each tick, whether the
    // move bumped something above, the blocks at the feet and head (a cobweb), the shield and the crouch
    private int knockLeft;
    private String knockWho;
    private double knockY0, knockRoom;
    private final StringBuilder knockTicks = new StringBuilder();
    // the motion probe: the knock probe starts on the hurt, which can come a tick apart from the knock or with none (a hit in
    // the hurt cooldown, a shield): of 533 knock probe lines of 16 Dec, 123 showed no rise at all. This one starts on what
    // Velocity A itself reads, the server's motion packet for the player: an upward motion received on the ground, then one
    // line when neither of the next two ticks rose, with what was round the body; the rises in between are counted
    private static volatile net.minecraft.world.phys.Vec3 motionIn;
    private static volatile boolean motionGround;
    private int motionLeft, motionRose;
    private double motionVy, motionY0, motionRoom;
    private String motionAt;
    private final StringBuilder motionTicks = new StringBuilder();
    private boolean lavaEntered;

    // baritone's logDebug goes nowhere unless chatDebug is on, which is most of what it says about why it stopped. the
    // collapse is static because the tap is, and so is the tick it stamps lines with (the path threads log too)
    private static final DebugCollapse BARITONE = new DebugCollapse();
    private static volatile long clientTick;

    // once, at startup
    public static void tapBaritone() {
        DebugTap.setSink(text -> BARITONE.offer(text.replace('\n', ' ').replace('\r', ' '), System.currentTimeMillis(), clientTick,
                Monitors::sayBaritone));
    }

    private static void sayBaritone(String text) {
        Debug.logInternal("baritone: " + text);
    }

    // (the buddy's fork, S137: the kind of place the feet are in, see PlaceWord, looked at every PLACE_EVERY ticks; a line each
    // time the word changes, and the word on every vitals line, so the rig can split time and hp lost by place. no behaviour
    // change)
    private static final int PLACE_EVERY = 20;
    private int placeTicks;
    private String place;
    private BlockPos placeAt;

    private void place(AltoClef mod, LocalPlayer player) {
        BlockPos at = player.blockPosition();
        var world = mod.getWorld();
        var floor = world.getBlockState(at.below());
        var cells = baritone.pathing.movement.CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        String word = adris.altoclef.util.helpers.PlaceWord.of(cells, baritone.pathing.movement.CliffAvoidance.onFortressBricks(floor),
                at.getX(), at.getY(), at.getZ());
        // moved a block or more since the last look, a second ago
        boolean moving = placeAt != null && placeAt.distManhattan(at) > 0;
        placeAt = at.immutable();
        if (word.equals(place)) {
            return;
        }
        place = word;
        String biome = world.getBiome(at).getRegisteredName();
        Debug.logInternal("place: " + word + " at " + at.getX() + "," + at.getY() + "," + at.getZ()
                + " [" + WorldHelper.getCurrentDimension().name().toLowerCase(Locale.ROOT) + "] biome "
                + biome.substring(biome.indexOf(':') + 1) + " floor " + BuiltInRegistries.BLOCK.getKey(floor.getBlock()).getPath()
                + (moving ? " moving" : " standing"));
    }

    // while the task runner is active, after it has ticked so the chain's task list is this tick's
    public void onActiveTick(AltoClef mod) {
        if (++placeTicks >= PLACE_EVERY) {
            placeTicks = 0;
            try {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null && mod.getWorld() != null) {
                    place(mod, player);
                }
            } catch (RuntimeException e) {
                broke("place", e);
            }
        }
        if (++vitalsTicks < VITALS_EVERY) {
            return;
        }
        vitalsTicks = 0;
        try {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                Debug.logInternal(vitals(mod, player));
            }
        } catch (RuntimeException e) {
            // a log line is never worth a crash in the tick, but a monitor that always throws should not look like a quiet one
            broke("vitals", e);
        }
    }

    private static final MonitorErrors ERRORS = new MonitorErrors();

    // the first throw from each monitor is said once, after that it stays swallowed. the saying can't throw either
    public static void broke(String monitor, RuntimeException error) {
        try {
            String line = ERRORS.first(monitor, error);
            if (line != null) {
                Debug.logInternal(line);
            }
        } catch (RuntimeException ignored) {
            // nothing left to tell
        }
    }

    // every tick, runner or not: the cursor can get stuck while we are idle too
    public void onTick(AltoClef mod) {
        clientTick++;
        try {
            BARITONE.flush(System.currentTimeMillis(), Monitors::sayBaritone);
        } catch (RuntimeException e) {
            broke("baritone tap", e);
        }
        try {
            watchLava(mod);
        } catch (RuntimeException e) {
            broke("lava", e);
        }
        try {
            watchStand(mod);
        } catch (RuntimeException e) {
            broke("stand", e);
        }
        if (++cursorTicks >= CURSOR_EVERY) {
            cursorTicks = 0;
            try {
                watchCursor();
            } catch (RuntimeException e) {
                broke("cursor", e);
            }
        }
        // last of the watchers: a TRACE DUMP from the stand or cursor watch should not find its lead up pushed out by our lines
        try {
            watchFall(mod);
        } catch (RuntimeException e) {
            broke("falltrace", e);
        }
    }

    // a live path is baritone holding an executor (the path on screen). paused, or stuck inside a movement, or starved of
    // input all still count, naming which is the whole job of the line. this runs ahead of baritone's own tick, so
    // paused/keys/state are as of the tick before
    private void watchStand(AltoClef mod) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        Baritone baritone = mod.getClientBaritone();
        StandWatch.Event event = standWatch.tick(StandReport.live(baritone), player.getX(), player.getY(), player.getZ());
        if (event == StandWatch.Event.OVER) {
            Debug.logInternal(Lines.standOver(standWatch.lastStand(), standWatch.overBecauseMoved()));
        } else if (event == StandWatch.Event.FIRE) {
            Debug.logInternal(StandReport.line(mod, baritone, player, standWatch.ticks(), BARITONE.latest(), clientTick - BARITONE.latestTick()));
            if (standWatch.wantsDump()) {
                // after the line, so the dump has it. the cooldown keeps this to one a minute with the other monitors
                Trace.dump("monitor:stand");
            }
        }
    }

    // one line per dip: standing in it, or the client saying the last hit was lava (a hop out still burns)
    private void watchLava(AltoClef mod) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        DamageSource source = player.hurtTime > 0 ? player.getLastDamageSource() : null;
        // only standing in it keeps the latch held: a lava hit that lingers after we climbed out must not eat the re-arm count
        boolean lava = player.isInLava() || (lavaLatch.armed() && source != null && source.is(DamageTypes.LAVA));
        lavaEntered = lavaLatch.tick(lava);
        if (lavaEntered) {
            Debug.logInternal(StandReport.lava(mod, mod.getClientBaritone(), player, WorldHelper.getCurrentDimension().name().toLowerCase(Locale.ROOT)));
        }
    }

    // every tick is a few array writes. the lines only get built when a nether fall passes 4 blocks or the lava line just fired
    // (the knock probe, above) a mob's hit starts it; each of the next three ticks adds its rise, its vertical motion and whether
    // the move bumped a block above; the third prints the line
    private void knockProbe(LocalPlayer player, Entity attacker) {
        if (attacker != null && attacker != player) {
            knockLeft = 3;
            knockWho = BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()).getPath();
            knockY0 = player.getY();
            knockRoom = roomAbove(player);
            knockTicks.setLength(0);
            var feet = player.level().getBlockState(player.blockPosition()).getBlock();
            var head = player.level().getBlockState(player.blockPosition().above()).getBlock();
            knockTicks.append(String.format(Locale.ROOT, "on ground %s, shield %s, crouch %s, feet %s, head %s, vy %.3f;",
                    player.onGround(), player.isBlocking(), player.isShiftKeyDown(), BuiltInRegistries.BLOCK.getKey(feet).getPath(),
                    BuiltInRegistries.BLOCK.getKey(head).getPath(), player.getDeltaMovement().y));
            return;
        }
        if (knockLeft <= 0) {
            return;
        }
        knockTicks.append(String.format(Locale.ROOT, " t%d rise %.3f vy %.3f%s", 4 - knockLeft, player.getY() - knockY0,
                player.getDeltaMovement().y, player.verticalCollision && !player.verticalCollisionBelow ? " bumped above" : ""));
        if (--knockLeft == 0) {
            Debug.logInternal(String.format(Locale.ROOT, "[knockprobe] hit by %s, room above the head %.2f, %s", knockWho, knockRoom, knockTicks));
        }
    }

    /** (MixinClientPlayNetHandler, the main thread) the server's motion for the local player, read by the next tick's probe */
    public static void motionPacket(LocalPlayer player, net.minecraft.world.phys.Vec3 movement) {
        motionGround = player.onGround();
        motionIn = movement;
        if (movement.y > 0.05 && adris.altoclef.util.helpers.PacketsEachTick.taking()) {
            Debug.logInternal(String.format(Locale.ROOT, "[motionprobe] a knock of vy %.3f after the frame's packets, taken before the next tick (packets_each_tick)", movement.y));
        }
    }

    // the ticks run after the packets they follow: the tick that takes a packet sees no move yet, the next two are the two
    // moves Velocity A compares (its "tick1" and "tick2")
    private boolean motionSeen;

    private void motionProbe(LocalPlayer player) {
        var in = motionIn;
        if (in != null) {
            motionIn = null;
            if (in.y > 0.05 && !motionSeen) {
                // once a game: the hook works and what it sees (no line at all says nothing about knocks without this)
                motionSeen = true;
                Debug.logInternal(String.format(Locale.ROOT, "[motionprobe] the first upward motion packet: vy %.3f, on the ground %s", in.y, motionGround));
            }
            if (in.y > 0.05 && motionGround) {
                motionLeft = 2;
                motionVy = in.y;
                motionY0 = player.getY();
                motionRoom = roomAbove(player);
                var feet = player.level().getBlockState(player.blockPosition()).getBlock();
                var head = player.level().getBlockState(player.blockPosition().above()).getBlock();
                var source = player.getLastDamageSource();
                motionAt = String.format(Locale.ROOT, "hurt %d by %s, shield %s, crouch %s, water %s, riding %s, flying %s, feet %s, head %s, vy now %.3f;",
                        player.hurtTime, source == null || source.getEntity() == null ? "-" : BuiltInRegistries.ENTITY_TYPE.getKey(source.getEntity().getType()).getPath(),
                        player.isBlocking(), player.isShiftKeyDown(), player.isInWater(), player.isPassenger(), player.isFallFlying(),
                        BuiltInRegistries.BLOCK.getKey(feet).getPath(), BuiltInRegistries.BLOCK.getKey(head).getPath(), player.getDeltaMovement().y);
                motionTicks.setLength(0);
                return;
            }
        }
        if (motionLeft <= 0) {
            return;
        }
        double rise = player.getY() - motionY0;
        motionTicks.append(String.format(Locale.ROOT, " t%d rise %.3f vy %.3f%s", 3 - motionLeft, rise, player.getDeltaMovement().y,
                player.verticalCollision && !player.verticalCollisionBelow ? " bumped above" : ""));
        if (rise > 0.001) {
            motionLeft = 0;
            motionRose++;
            return;
        }
        if (--motionLeft == 0) {
            Debug.logInternal(String.format(Locale.ROOT, "[motionprobe] no rise after a knock of vy %.3f on the ground, room above the head %.2f, %s%s (%d knocks rose since the last line)",
                    motionVy, motionRoom, motionAt, motionTicks, motionRose));
            motionRose = 0;
        }
    }

    // how far the body can rise before it touches a block above, up to 2.5
    static double roomAbove(LocalPlayer player) {
        var box = player.getBoundingBox();
        double room = 0;
        for (double d = 0.05; d <= 2.5001; d += 0.05) {
            if (!player.level().noCollision(player, box.move(0, d, 0))) {
                return room;
            }
            room = d;
        }
        return room;
    }

    private void watchFall(AltoClef mod) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        // whatever the executor ran since our last look, not what the path points at now: by now a failed movement is
        // cancelled and a finished one has handed over, and their status + place is the part worth reading
        Movement movement = mod.getClientBaritone().getPathingBehavior().takeTicked();
        Object place = null;
        if (movement instanceof MovementTraverse traverse) {
            place = traverse.lastPlace();
        }
        // hurtTime stays up for ten ticks, only the tick it starts is a hit
        boolean hit = player.hurtTime > lastHurtTime;
        lastHurtTime = player.hurtTime;
        Entity attacker = null;
        if (hit && player.getLastDamageSource() != null) {
            attacker = player.getLastDamageSource().getEntity();
        }
        var move = player.getDeltaMovement();
        if (attacker != null) {
            // the knock itself shows in the ring over the next ticks, this is the who and where
            Debug.logInternal(String.format(Locale.ROOT, "[falltrace] hit by %s at %.2f %.2f %.2f, we are at %.2f %.2f %.2f vel %.3f %.3f %.3f",
                    BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()).getPath(), attacker.getX(), attacker.getY(), attacker.getZ(), player.getX(), player.getY(), player.getZ(),
                    move.x, move.y, move.z));
        }
        knockProbe(player, attacker);
        motionProbe(player);
        var input = player.input.keyPresses;
        byte keys = (byte) ((input.forward() ? FallTrace.FORWARD : 0) | (input.backward() ? FallTrace.BACK : 0)
                | (input.left() ? FallTrace.LEFT : 0) | (input.right() ? FallTrace.RIGHT : 0)
                | (input.sprint() ? FallTrace.SPRINT : 0) | (input.jump() ? FallTrace.JUMP : 0) | (input.shift() ? FallTrace.SNEAK : 0));
        Goal goal = mod.getClientBaritone().getPathingBehavior().getGoal();
        fallTrace.push(player.getX(), player.getY(), player.getZ(), move.x, move.y, move.z, player.onGround(), (float) player.fallDistance, keys,
                player.getYRot(), player.getXRot(), player.verticalCollision, player.verticalCollisionBelow, player.level().getBlockState(underFeet.set(player.getBlockX(), player.getBlockY() - 1, player.getBlockZ())).getBlock(), movement, movement == null ? null : movement.status(), place, goal, player.input.getClass(),
                player.isBlocking(), hit, attacker == null ? -1 : attacker.getId(), attacker == null ? 0 : attacker.getX(), attacker == null ? 0 : attacker.getY(),
                attacker == null ? 0 : attacker.getZ());
        // ahead of the dump, the tick that dumps is already in it
        String carried = fallTrace.carriedLine(Monitors::fallMoveName);
        if (carried != null) {
            Debug.logInternal(carried);
        }
        boolean nether = WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.NETHER;
        if (fallTrace.falling(nether, (float) player.fallDistance) | lavaEntered) {
            dumpFall();
        }
        if (lavaEntered) {
            fallTrace.carryOn();
        }
    }

    private void dumpFall() {
        for (int i = 0; i < fallTrace.size(); i++) {
            Debug.logInternal(fallTrace.line(i, Monitors::fallMoveName));
        }
    }

    private static String fallMoveName(Object m) {
        return m instanceof Movement mv ? mv.getClass().getSimpleName() + " " + mv.getSrc().toShortString() + "->" + mv.getDest().toShortString() : "none";
    }

    private void watchCursor() {
        ItemStack carried = StorageHelper.getItemStackInCursorSlot();
        boolean screen = Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>;
        long now = System.currentTimeMillis();
        if (cursorWatch.tick(!carried.isEmpty(), screen, now)) {
            Debug.logInternal(Lines.cursorStuck(name(carried.getItem()), carried.getCount(), cursorWatch.stuckMs(now) / 1000));
            Trace.dump("monitor:cursor");
        }
    }

    private String vitals(AltoClef mod, LocalPlayer player) {
        ItemStack carried = StorageHelper.getItemStackInCursorSlot();
        ItemStack held = player.getMainHandItem();
        BlockPos at = player.blockPosition();
        TaskChain chain = mod.getTaskRunner().getCurrentTaskChain();
        String task = "";
        if (chain != null) {
            List<Task> tasks = chain.getTasks();
            if (!tasks.isEmpty()) {
                task = String.valueOf(tasks.get(0));
            }
        }
        Vitals.Gamer gamer = mod.getUserTaskChain().getCurrentTask() instanceof GamerTask g ? g.vitals() : null;
        String line = Vitals.format(player.getHealth(), player.getAbsorptionAmount(), player.getFoodData().getFoodLevel(),
                player.getFoodData().getSaturationLevel(), player.getArmorValue(), held.isEmpty() ? null : name(held.getItem()),
                carried.isEmpty() ? null : name(carried.getItem()), carried.getCount(), at.getX(), at.getY(), at.getZ(),
                WorldHelper.getCurrentDimension().name().toLowerCase(Locale.ROOT), chain == null ? null : chain.getClass().getSimpleName(), task, gamer,
                StandReport.pathWord(mod.getClientBaritone()), standWatch.stillTicks(), player.isInWater());
        // (the buddy's fork, steering 142: the danger meter's level, T and risk on every vitals line, so each 5 s sample is one row of
        // exposure for weighing risk later; before chain=, as the rig's readers (livewatch, drillrun, stall) read chain= and task=
        // side by side and drillrun keeps the tail after task=. no behaviour change)
        try {
            var reading = adris.altoclef.util.helpers.DangerShadow.last();
            // (S137: and the place word, see place())
            String danger = (place == null ? "" : " place=" + place)
                    + " danger=" + adris.altoclef.util.helpers.DangerShadow.level().word()
                    + (reading == null ? "" : " dT=" + adris.altoclef.util.helpers.DangerMeter.num(reading.t())
                    + " risk=" + adris.altoclef.util.helpers.DangerMeter.num(reading.risk()));
            int k = line.indexOf(" chain=");
            line = k < 0 ? line + danger : line.substring(0, k) + danger + line.substring(k);
        } catch (RuntimeException ignored) {
            // (a log line never takes the tick down)
        }
        return line;
    }

    private static String name(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }
}
