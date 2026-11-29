package adris.altoclef.tasks.construction.compound;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.HomePortal;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * (Tuning base_portal_cast, on; the maintainer's rule) The portal of an order into the nether from a stocked base, made at
 * home before the buddy sets out (HomePortal). A portal that stands within HomePortal.STANDS_NEAR blocks of the bed is the
 * base's, and nothing is built. With none, a frame of the bag's ten obsidian (ConstructNetherPortalObsidianTask), or else a
 * cast from the lava buckets and the water bucket the stocking pass took, the bag's obsidian in the frame's sides first
 * (ConstructNetherPortalBucketTask, whose cast pieces keep their own safety round the lava), goes up at a site near the bed
 * outside the base guard's box (HomePortal.site) and is lit. Ends with the portal lit or found standing, remembered as the
 * base's portal for the rest of the order; or with no way at home (too few makings, no site), and the order goes its own
 * way. One line in the log says which, from what, and why no portal counted.
 */
public class HomePortalTask extends Task {

    private final BlockPos _bed;
    // the base guard's reach round the bed: the frame goes up outside it
    private final int _guard;

    private boolean _looked;
    private String _noneCounted;
    private HomePortal.Way _way;
    // the bag's obsidian and lava buckets when the way was chosen, for the lines
    private int _obsidian, _lava;
    // every site handed out, the last one the frame's now
    private final List<BlockPos> _sites = new ArrayList<>();
    private BlockPos _site;
    private Task _build;

    private boolean _done;
    // what came of it: "standing", the way's words, or "none"; why (none: why not; built: why no portal counted), and the
    // portal's cell to walk into
    private String _result, _why;
    private BlockPos _portal;

    public HomePortalTask(BlockPos bed, int guard) {
        _bed = bed.immutable();
        _guard = guard;
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getBehaviour().push();
        // the frame's makings are never thrown for room or used as a block to stand on
        mod.getBehaviour().addProtectedItems(Items.OBSIDIAN, Items.LAVA_BUCKET, Items.WATER_BUCKET, Items.FLINT_AND_STEEL);
        mod.getBlockTracker().trackBlock(Blocks.NETHER_PORTAL);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_done) return null;
        if (WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            // the frame under way and the buddy in the nether: the light or a step after it took the buddy through the portal
            // just made, before this tick saw it lit. the base's portal all the same, and the order goes on from the nether
            if (_build != null && _site != null && WorldHelper.getCurrentDimension() == Dimension.NETHER) {
                Debug.logInternal(String.format(Locale.ROOT, "base portal: %s lit at %s, %.0f blocks from the bed, from the bag's %s; built at home as no portal counted: %s; the buddy went through it at once (base_portal_cast)",
                        _way.words, _site.toShortString(), across(_site), makings(), _noneCounted));
                return end(mod, _way.words, _site, _noneCounted);
            }
            return end(mod, "none", null, "not in the overworld");
        }
        // the frame lit: the base's portal from now on
        if (_site != null && mod.getWorld().getBlockState(_site.above()).is(Blocks.NETHER_PORTAL)) {
            Debug.logInternal(String.format(Locale.ROOT, "base portal: %s lit at %s, %.0f blocks from the bed, from the bag's %s; built at home as no portal counted: %s (base_portal_cast)",
                    _way.words, _site.toShortString(), across(_site), makings(), _noneCounted));
            return end(mod, _way.words, _site, _noneCounted);
        }
        if (!_looked) {
            _looked = true;
            Optional<BlockPos> standing = HomePortal.standingNear(mod, _bed);
            if (standing.isPresent()) {
                Debug.logInternal(String.format(Locale.ROOT, "base portal: the standing portal at %s, %.0f blocks from the bed, is the base's; none built (base_portal_cast)",
                        standing.get().toShortString(), across(standing.get())));
                return end(mod, "standing", standing.get(), null);
            }
            _noneCounted = String.format(Locale.ROOT, "none within %.0f blocks of the bed in the loaded chunks nor known to the tracker", HomePortal.STANDS_NEAR);
        }
        if (_way == null) {
            _obsidian = mod.getItemStorage().getItemCount(Items.OBSIDIAN);
            _lava = mod.getItemStorage().getItemCount(Items.LAVA_BUCKET);
            boolean water = mod.getItemStorage().hasItem(Items.WATER_BUCKET);
            boolean flint = mod.getItemStorage().hasItem(Items.FLINT_AND_STEEL);
            _way = HomePortal.way(_obsidian, _lava, water, flint);
            if (_way == HomePortal.Way.NONE) {
                String why = HomePortal.whyNone(_obsidian, _lava, water, flint);
                Debug.logInternal("base portal: none built at home, " + why + "; no portal counted: " + _noneCounted
                        + "; the order's own way to the nether (base_portal_cast)");
                return end(mod, "none", null, why);
            }
        }
        if (_build == null) {
            BlockPos site = nextSite(mod);
            if (site == null) {
                String why = "no site within " + HomePortal.SITE_FAR + " blocks of the bed outside the " + _guard + " the order keeps whole";
                Debug.logInternal("base portal: none built at home, " + why + " (base_portal_cast)");
                return end(mod, "none", null, why);
            }
            Debug.logInternal(String.format(Locale.ROOT, "base portal: %s goes up at %s, %.0f blocks from the bed, from the bag's %s; no portal counted: %s (base_portal_cast)",
                    _way.words, site.toShortString(), across(site), makings(), _noneCounted));
            _build = _way == HomePortal.Way.OBSIDIAN ? new ConstructNetherPortalObsidianTask().at(site, this::nextSite)
                    : new ConstructNetherPortalBucketTask().at(site, this::nextSite);
        }
        if (_build instanceof ConstructNetherPortalObsidianTask f && f.noSite() || _build instanceof ConstructNetherPortalBucketTask c && c.noSite()) {
            String why = "no site left within " + HomePortal.SITE_FAR + " blocks of the bed after " + _sites.size() + " given up";
            Debug.logInternal("base portal: " + _way.words + " given up at home, " + why + " (base_portal_cast)");
            return end(mod, "none", null, why);
        }
        setDebugState("Building the base's portal: " + _way.words + " at " + _site.toShortString());
        return _build;
    }

    // the next site near the bed, none within HomePortal.SITE_AWAY of one given before; the frame tasks ask it again when they
    // give a site up
    private BlockPos nextSite(AltoClef mod) {
        BlockPos s = HomePortal.site(HomePortal.grid(mod), _bed, _guard, _sites);
        if (s != null) {
            if (_site != null) {
                Debug.logInternal("base portal: the site at " + _site.toShortString() + " given up, the next at " + s.toShortString() + " (base_portal_cast)");
            }
            _sites.add(s);
            _site = s;
        }
        return s;
    }

    private Task end(AltoClef mod, String result, BlockPos portal, String why) {
        _done = true;
        _result = result;
        _why = why;
        _portal = portal;
        if (portal != null) {
            HomePortal.remember(portal);
            // the tracker of the world the buddy is in: an overworld portal is no block of the nether's
            if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) mod.getBlockTracker().addBlock(Blocks.NETHER_PORTAL, portal);
        }
        return null;
    }

    private double across(BlockPos p) {
        return Math.hypot(p.getX() - _bed.getX(), p.getZ() - _bed.getZ());
    }

    private String makings() {
        return _way == HomePortal.Way.OBSIDIAN ? _obsidian + " obsidian"
                : _lava + " lava buckets" + (_obsidian > 0 ? " and " + Math.min(_obsidian, HomePortal.SIDES) + " obsidian for the sides" : "");
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.NETHER_PORTAL);
        mod.getBehaviour().pop();
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HomePortalTask t && t._bed.equals(_bed) && t._guard == _guard;
    }

    @Override
    protected String toDebugString() {
        return "The base's portal by the bed at " + _bed.toShortString();
    }

    @Override
    protected String toHudString() {
        return "Building the base's portal";
    }

    /** "standing", "a frame of obsidian", "a cast from lava buckets" or "none"; null while it runs. */
    public String result() {
        return _result;
    }

    /** None: why not. Built: why no portal counted. Null otherwise. */
    public String why() {
        return _why;
    }

    /** The base's portal (a cell to walk into), null for none. */
    public BlockPos portal() {
        return _portal;
    }

    /** The bag's obsidian and lava buckets when the way was chosen (0 before). */
    public int obsidian() {
        return _obsidian;
    }

    public int lava() {
        return _lava;
    }

    /** The sites handed out, the last the frame's. */
    public List<BlockPos> sites() {
        return List.copyOf(_sites);
    }
}
