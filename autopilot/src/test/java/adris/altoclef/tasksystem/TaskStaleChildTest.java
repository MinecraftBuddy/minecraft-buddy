package adris.altoclef.tasksystem;

import static org.junit.Assert.assertEquals;

import adris.altoclef.AltoClef;
import org.junit.Before;
import org.junit.Test;

// a stopped child stays the task's child, and a new child that isEqual to it is not taken: the old one is ticked again. a
// task that keeps its own handle on the child it hands out must drop the old one first (CollectStrippedBambooTask's placer)
public class TaskStaleChildTest {
    private TaskChain chain;

    @Before
    public void setUp() {
        chain = new TaskChain(new TaskRunner(null)) {
            @Override
            protected void onStop(AltoClef mod) {
            }

            @Override
            public void onInterrupt(AltoClef mod, TaskChain other) {
            }

            @Override
            protected void onTick(AltoClef mod) {
            }

            @Override
            public float getPriority(AltoClef mod) {
                return 0;
            }

            @Override
            public boolean isActive() {
                return true;
            }

            @Override
            public String getName() {
                return "test";
            }
        };
    }

    // equal to any other of its class, as PlaceBlockNearbyTask is to any placer of the same block
    private static class Child extends Task {
        int ticks;

        @Override
        protected void onStart(AltoClef mod) {
        }

        @Override
        protected Task onTick(AltoClef mod) {
            ticks++;
            return null;
        }

        @Override
        protected void onStop(AltoClef mod, Task interruptTask) {
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof Child;
        }

        @Override
        protected String toDebugString() {
            return "child";
        }
    }

    // hands out its own child, forgets it on a stop, and makes a new one when it has none
    private static class Parent extends Task {
        final boolean drops;
        Child child;

        Parent(boolean drops) {
            this.drops = drops;
        }

        @Override
        protected void onStart(AltoClef mod) {
        }

        @Override
        protected Task onTick(AltoClef mod) {
            if (child == null) {
                if (drops) dropChild(mod);
                child = new Child();
            }
            return child;
        }

        @Override
        protected void onStop(AltoClef mod, Task interruptTask) {
            child = null;
        }

        @Override
        protected boolean isEqual(Task other) {
            return other == this;
        }

        @Override
        protected String toDebugString() {
            return "parent";
        }
    }

    private int ticksOfNewChildAfterAStop(boolean drops) {
        Parent p = new Parent(drops);
        p.tick(null, chain);
        p.tick(null, chain);
        p.stop(null);
        p.tick(null, chain);
        p.tick(null, chain);
        p.tick(null, chain);
        return p.child.ticks;
    }

    @Test
    public void withoutTheDropTheNewChildNeverRuns() {
        assertEquals(0, ticksOfNewChildAfterAStop(false));
    }

    @Test
    public void withTheDropTheNewChildIsTheOneTicked() {
        assertEquals(3, ticksOfNewChildAfterAStop(true));
    }
}
