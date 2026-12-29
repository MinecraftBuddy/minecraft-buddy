package adris.altoclef.util.helpers;

import baritone.Baritone;
import baritone.utils.ToolSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

// which stack to break a block with. the choosing is plain numbers (the tests feed it those, item tags are not bound
// outside a world so a real pickaxe reads as "not correct for anything" there), StorageHelper does the looking at slots
// and the caller does the equipping
public final class ToolPick {
    private ToolPick() {
    }

    // one stack as it matters for one block. speed is what ToolSet.calculateSpeedVsBlock says (progress per tick, bigger is faster).
    // soft is wood or gold (all the durability of a wet noodle, kept for last), maxDamage is how tough the material is and left is
    // what this one has left, those three are the wear chain
    public record Option(boolean tool, boolean correct, boolean shears, double speed, boolean sword, boolean soft, int maxDamage, int left) {
        public Option(boolean tool, boolean correct, boolean shears, double speed) {
            this(tool, correct, shears, speed, false, false, 0, 0);
        }
    }

    public static Option optionOf(ItemStack stack, BlockState state) {
        // itemSaver's nearly dead tools are not options, same rule as ToolSet so the bag and the hotbar agree
        boolean saved = Baritone.settings().itemSaver.value && stack.getMaxDamage() > 1
                && stack.getDamageValue() + Baritone.settings().itemSaverThreshold.value >= stack.getMaxDamage();
        boolean tool = !saved && ItemHelper.isTool(stack.getItem());
        boolean shears = stack.getItem() == Items.SHEARS && ItemHelper.areShearsEffective(state.getBlock());
        // only a tool that could matter gets the speed worked out, most of a bag is cobble and food
        boolean worthAsking = (tool || shears) && !stack.isEmpty();
        boolean sword = tool && ItemHelper.isSword(stack.getItem());
        boolean correct = tool && stack.isCorrectToolForDrops(state);
        boolean soft = false;
        if (tool && correct) {
            String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            soft = name.startsWith("wooden_") || name.startsWith("golden_");
        }
        return new Option(tool, correct, shears, worthAsking ? ToolSet.calculateSpeedVsBlock(stack, state) : 0,
                sword, soft, stack.getMaxDamage(), stack.getMaxDamage() - stack.getDamageValue());
    }

    public static List<Option> optionsOf(List<ItemStack> stacks, BlockState state) {
        List<Option> out = new ArrayList<>(stacks.size());
        for (ItemStack stack : stacks) {
            out.add(optionOf(stack, state));
        }
        return out;
    }

    // "iron_pickaxe", or "bare hand" for nothing. for log lines
    public static String nameOf(ItemStack stack) {
        return stack.isEmpty() ? "bare hand" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    // negative when a should be used before b: not wood or gold, then the tougher the material the later, then the fewer
    // uses left the sooner. a spare stone pick goes before the iron one and a half dead one before a fresh one
    public static int chainOrder(Option a, Option b) {
        if (a.soft() != b.soft()) return a.soft() ? 1 : -1;
        if (a.maxDamage() != b.maxDamage()) return Integer.compare(a.maxDamage(), b.maxDamage());
        return Integer.compare(a.left(), b.left());
    }

    // a tool that is no faster than the bare hand just eats durability (dirt, sand, glass), ToolSet skips those
    public static boolean noBetterThanHand(boolean damageable, double speed, double handSpeed) {
        return damageable && speed <= handSpeed;
    }

    // index of the stack to swing, -1 when nothing in there beats the bare hand (handSpeed), settings as they are right now
    public static int best(List<Option> options, double handSpeed) {
        return best(options, handSpeed, Baritone.settings().toolWearChain.value, Baritone.settings().useSwordToMine.value);
    }

    // the right tool for the block wins when we have one (shears jump the queue on leaves and friends). when nobody has the
    // right tool the fastest wrong one still beats a bucket: iron on obsidian takes 42 s and a bucket takes 250, and
    // an empty answer here used to mean "keep swinging whatever is in the hand"
    public static int best(List<Option> options, double handSpeed, boolean chain, boolean swords) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).shears()) {
                // shears take priority over leaf blocks
                return i;
            }
        }
        int right = chain ? chainBest(options) : -1;
        if (right < 0) {
            right = fastestRightTool(options, swords);
        }
        return right >= 0 ? right : fastestWrongTool(options, handSpeed, swords);
    }

    // swords only mine when the setting says so. they cost twice the durability per block
    private static boolean usable(Option o, boolean swords) {
        return o.tool() && (swords || !o.sword());
    }

    // the chain: of the right tools (never swords, those are the fallbacks below) the one that is next to die
    private static int chainBest(List<Option> options) {
        int best = -1;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            if (!o.tool() || o.sword() || !o.correct()) continue;
            if (best < 0 || chainOrder(o, options.get(best)) < 0) {
                best = i;
            }
        }
        return best;
    }

    private static int fastestRightTool(List<Option> options, boolean swords) {
        int best = -1;
        double highest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            if (usable(o, swords) && o.correct() && o.speed() > highest) {
                highest = o.speed();
                best = i;
            }
        }
        return best;
    }

    // strictly faster than the bare hand or it isn't worth the swap. same idea as baritone's ToolSet.getBestSlot, which
    // never asks whether the tool is "correct" at all
    private static int fastestWrongTool(List<Option> options, double handSpeed, boolean swords) {
        double highest = handSpeed;
        int best = -1;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            if (usable(o, swords) && o.speed() > highest) {
                highest = o.speed();
                best = i;
            }
        }
        return best;
    }

    // (Tuning leaf_loot_hand, a fault fix of 28 Dec 2026, on) an order for what falls out of leaves (an apple, a sapling): shears and
    // Silk Touch give the leaves themselves and never that, and shears come first on leaves. while such an order mines
    // (MineAndCollectTask, a wall clock time that runs out by itself) they are no tool for a leaf
    private static volatile long leafLootUntil;

    public static void leafLoot(long untilMillis) {
        leafLootUntil = untilMillis;
    }

    public static boolean leafLootOn() {
        return Tuning.get("leaf_loot_hand", 0) > 0;
    }

    // the order's blocks hold leaves and none of what it wants is one of those blocks itself
    public static boolean wantsLeafLoot(net.minecraft.world.level.block.Block[] blocks, java.util.Collection<net.minecraft.world.item.Item> wanted) {
        boolean leaves = false;
        for (net.minecraft.world.level.block.Block b : blocks) {
            if (!(b instanceof net.minecraft.world.level.block.LeavesBlock)) continue;
            if (wanted.contains(b.asItem())) return false;
            leaves = true;
        }
        return leaves;
    }

    // (Tuning pack_leaf_hoe) the hoe made for the leaves, null for none: only with no hoe in the bag and nothing the bag lacks. iron
    // breaks a leaf in one tick, stone in two, a bare hand in six. an iron hoe is worn out after 250 leaves and an apple falls out
    // of one in two hundred: with the iron gone the next one is stone (realfort-hak2-proef run 2 went on by hand, 29 Dec 2026)
    public static String leafHoeToMake(boolean hoe, int iron, int rock, int sticks, boolean table) {
        if (hoe || sticks < 2 || !table) return null;
        if (iron >= 2) return "iron_hoe";
        return rock >= 2 ? "stone_hoe" : null;
    }

    // this stack would spoil the leaf's drop for the order under way
    public static boolean leafKeptOff(ItemStack stack, BlockState state) {
        return !stack.isEmpty() && state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock && leafLootOn()
                && System.currentTimeMillis() <= leafLootUntil && (stack.is(Items.SHEARS) || silk(stack));
    }

    private static List<Option> leafOff(List<ItemStack> stacks, BlockState state, List<Option> options) {
        List<Option> out = options;
        for (int i = 0; i < stacks.size(); i++) {
            if (!leafKeptOff(stacks.get(i), state)) continue;
            if (out == options) out = new ArrayList<>(options);
            out.set(i, NOT_A_TOOL);
        }
        return out;
    }

    // the real thing: these stacks against this block
    public static int best(List<ItemStack> stacks, BlockState state) {
        int rock = rockIndex(stacks, state);
        if (rock >= 0) return rock;
        return best(silkOff(stacks, kitOff(stacks, state, leafOff(stacks, state, optionsOf(stacks, state)))), ToolSet.calculateSpeedVsBlock(ItemStack.EMPTY, state));
    }

    // (Tuning tool_silk_last, a fault fix of 16 Dec 2026, on) a Silk Touch tool is kept for the jobs only it does: while another
    // tool in the list (not a sword) is right for the block, the Silk Touch one is no option. the wear chain takes the tool next
    // to die and reads no enchantment, so a Silk Touch pickaxe in the bag could dig a diamond, coal, lapis or redstone order's
    // ore, and the ore came home as its block; a player's base may hold one, and the pack takes pickaxes by tier
    public static boolean silkLastOn() {
        return Tuning.get("tool_silk_last", 0) > 0;
    }

    // the stack carries Silk Touch
    public static boolean silk(ItemStack stack) {
        net.minecraft.world.item.enchantment.ItemEnchantments en = stack.getEnchantments();
        for (net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> h : en.keySet()) {
            if (h.is(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH) && en.getLevel(h) > 0) return true;
        }
        return false;
    }

    private static List<Option> silkOff(List<ItemStack> stacks, List<Option> options) {
        if (!silkLastOn()) return options;
        List<Boolean> silk = new ArrayList<>(stacks.size());
        boolean any = false;
        for (ItemStack stack : stacks) {
            boolean s = !stack.isEmpty() && silk(stack);
            any |= s;
            silk.add(s);
        }
        // (withoutKit: the flagged ones made no tool when another, not a sword, is right for the block)
        return any ? withoutKit(options, silk) : options;
    }

    // (Tuning kit_diamond_off_rock, a fix of 14 Nov 2026, on) the kit's diamond pickaxe (it goes into the nether) stays off a
    // block a stone pickaxe takes as well (the rock, cobble, coal, iron) while any other pickaxe in the list is right for it, the
    // wooden one too: the wear chain put it after the diamond one (wood is kept for last). look 98: the gold mine's rock took
    // about 1350 of its 1561 uses in every gap with no stone pickaxe in the bag, and it was gone before the gold was in.
    // BranchMineTask turns it on, in the wide band's scope, until a wall clock time, and makes a stone pickaxe from the mine's
    // stone when nothing else is there; an ore that needs more than stone still gets it, and so does the rock when nothing
    // else in the list could dig it
    private static volatile long kitOffUntil;
    private static ItemStack stonePick;

    public static void kitOffRock(long untilMillis) {
        kitOffUntil = untilMillis;
    }

    public static void kitOffRockOff() {
        kitOffUntil = 0;
    }

    // the kit's pickaxe: diamond or netherite
    public static boolean kitPick(ItemStack stack) {
        return stack.is(Items.DIAMOND_PICKAXE) || stack.is(Items.NETHERITE_PICKAXE);
    }

    // the kit's pickaxe is kept off this block now (the rule on, and a stone pickaxe takes the block)
    public static boolean kitOffFor(BlockState state) {
        if (System.currentTimeMillis() > kitOffUntil) return false;
        if (stonePick == null) stonePick = new ItemStack(Items.STONE_PICKAXE);
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && stonePick.isCorrectToolForDrops(state);
    }

    // this stack is the kit's pickaxe and kept off this block
    public static boolean keptOff(ItemStack stack, BlockState state) {
        return kitPick(stack) && kitOffFor(state);
    }

    private static final Option NOT_A_TOOL = new Option(false, false, false, 0);

    // the options with the kit's pickaxes made no tool, when another one (not a sword) is right for the block; else as they are
    public static List<Option> withoutKit(List<Option> options, List<Boolean> kit) {
        boolean other = false;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            if (!kit.get(i) && o.tool() && !o.sword() && o.correct()) {
                other = true;
                break;
            }
        }
        if (!other) return options;
        List<Option> out = new ArrayList<>(options);
        for (int i = 0; i < out.size(); i++) {
            if (kit.get(i)) out.set(i, NOT_A_TOOL);
        }
        return out;
    }

    private static List<Option> kitOff(List<ItemStack> stacks, BlockState state, List<Option> options) {
        if (!kitOffFor(state)) return options;
        List<Boolean> kit = new ArrayList<>(stacks.size());
        boolean any = false;
        for (ItemStack stack : stacks) {
            boolean k = kitPick(stack);
            any |= k;
            kit.add(k);
        }
        return any ? withoutKit(options, kit) : options;
    }

    // (Tuning gold_rock_iron, 14 Nov 2026) the gold mine digs its rock with an iron pickaxe the kit can spare. the wear chain
    // takes a spare stone pickaxe first, and on deepslate stone takes 23 ticks a block, iron 15: the mine's tunnel ran at about
    // half speed. BranchMineTask says how many unworn pickaxes of iron or better the bag holds beyond the kit's (-1: off), until
    // a wall clock time, so an ore taken within the mine (another task for a moment) is dug to with it as well. never the
    // diamond pickaxe or better: only iron ones are asked
    private static volatile int rockFree = -1;
    private static volatile long rockUntil;

    public static void rockIron(int free, long untilMillis) {
        rockFree = free;
        rockUntil = untilMillis;
    }

    public static void rockIronOff() {
        rockFree = -1;
    }

    // rock: stone, deepslate, tuff, granite, diorite, andesite
    public static boolean rock(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD);
    }

    // one stack as the rock pick sees it: an iron pickaxe, not kept back by itemSaver and right for the block, worn past
    // ToolWear's line (the kit no longer counts it), and the uses it has left
    public record RockOption(boolean iron, boolean usable, boolean worn, int left) {
    }

    // the iron pickaxe to dig rock with, -1 for none (the wear chain's choice then, a stone one): the one with the fewest uses
    // left, as long as it is worn already or one unworn is free beyond the kit's. a worn one goes first, so the kit's count
    // drops only by a pick that was free
    public static int rockPick(List<RockOption> options, int free) {
        int best = -1;
        for (int i = 0; i < options.size(); i++) {
            RockOption o = options.get(i);
            if (!o.iron() || !o.usable()) continue;
            if (best < 0 || o.left() < options.get(best).left()) best = i;
        }
        if (best < 0) return -1;
        return options.get(best).worn() || free > 0 ? best : -1;
    }

    // the rock pick's index in these stacks for this block, -1 when it is off, the block is no rock or no iron pickaxe will do
    static int rockIndex(List<ItemStack> stacks, BlockState state) {
        int free = rockFree;
        if (free < 0 || System.currentTimeMillis() > rockUntil || !rock(state)) return -1;
        List<RockOption> options = new ArrayList<>(stacks.size());
        for (ItemStack stack : stacks) {
            boolean iron = stack.is(Items.IRON_PICKAXE);
            Option o = iron ? optionOf(stack, state) : null;
            options.add(new RockOption(iron, o != null && o.tool() && o.correct(),
                    iron && ToolWear.wornOut(stack.getDamageValue(), stack.getMaxDamage()), stack.getMaxDamage() - stack.getDamageValue()));
        }
        return rockPick(options, free);
    }

    // the one tool the chain would use for this block, -1 if no tool of the right kind and tier. ToolSet.getBestSlot and the
    // hotbar bring-down both ask it
    public static int chainIndex(List<ItemStack> stacks, BlockState state) {
        // (gold_rock_iron) the gold mine's rock to a spare iron pickaxe, ahead of the chain's stone one
        int rock = rockIndex(stacks, state);
        if (rock >= 0) return rock;
        // (kit_diamond_off_rock) the kit's diamond pickaxe off the rock while another pickaxe digs it
        List<Option> options = kitOff(stacks, state, leafOff(stacks, state, optionsOf(stacks, state)));
        // shears jump the queue in best(), the chain stays out of their way
        for (Option o : options) {
            if (o.shears()) return -1;
        }
        return chainBest(options);
    }
}
