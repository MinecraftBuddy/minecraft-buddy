package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * Every static of the buddy's obtain code (Obtain*, Alto, Failures) that can hold state from one order to the next is in
 * RunMemories, reset by Obtain.start itself, or allowed below with a reason. A new one that is neither fails here: put it in
 * RunMemories (measured, and cleared on a fresh run), reset it in Obtain.start, or allow it with the reason it is no memory of
 * the world. Work is not scanned (the buddy's other jobs share it); its bad stands are in RunMemories.
 */
class RunMemoriesGuardTest {
	private static final String C = "net.milenco.buddy.client.";

	/** "Class#field,field" and the reason. */
	private static final Map<String, String> ALLOWED = Map.ofEntries(
		Map.entry("Obtain#item,count,by,since,stepSince,step,exec,startHad,steps,retries,resting,rest,watching,watchAsked",
			"the order under way itself, set by start and stop"),
		Map.entry("Obtain#blocked,tooDeep,fails,placed,kitNoted,kitUnmet,kitRetryAt,furnaceFull,badStations,sopranoEnds,deep,foodAfterHome,"
			+ "foodTriedAt,homeTriedAt,goldTriedAt,boatTriedAt,boatLook,holeOffUntil,holeStarted,upFailedAt,dryFailedAt,armourLook,"
			+ "wasMidFrame,armourFor,fleeFrom,standUntil,beatenAt,junkHeld,thrownId,junkAsk,"
			+ "packPending,gotSaid,safeWayAsked,brewPending,brewTopUp,portalPending,homeTries,homeOff,lineHome,homeLabel,secondHome,secondAir,"
			+ "spawnTapSince,storePending,storeKeep,storeFails,storeTotal,storeSaid,storeWaitWhy,storeWaitSaidAt,returnPending,returnDone,goldTurns,goldPending,nightWait,"
			+ "nightWaitGaveUpAt,deepNightTold,stretchHoleFrom,kitLookAt,slimeWayNext,slimeWays,shelterGaveUpAt,junkThrows,junkBrakeUntil",
			"reset by Obtain.start for every order"),
		Map.entry("Obtain#homeBed,chanceLine", "set by Obtain.start for every order"),
		Map.entry("Obtain#packSince,brewSince,portalSince,homeRunHere",
			"of the step at home under way (the pass, the brew, the portal, the home run): set as it begins, read only while it runs or as it ends"),
		Map.entry("Obtain#nightWaitFor,nightWaitFrom,nightWaitGaveUpTime,shelterGaveUpTime,secondWaitFrom,secondWalkAt",
			"set beside a field Obtain.start resets (nightWait, nightWaitGaveUpAt, shelterGaveUpAt, secondHome), read only while that one is set"),
		Map.entry("Obtain#listed", "the panel's list of items, written once per start of the game"),
		Map.entry("Obtain#last", "the last order's end, for the panel"),
		Map.entry("Obtain#lastPlayer,lastDim", "the player and dimension of the last tick: what the buddy is now, not what it knew"),
		Map.entry("Obtain#nextStatus,junkAskTick,junkWaitFrom,stillTicks,thrownN,thrownPrev,thrownTick,fleeHp",
			"a clock or count of a few seconds within one step"),
		Map.entry("Obtain#wantedLater", "what the order under way wants later, set by its plan"),
		Map.entry("ObtainSafe#DANGER", "the danger marks, cleared by Obtain.start (ObtainSafe.forget) for every order"),
		Map.entry("ObtainSafe#nextWatch,edging,braced", "a clock or a flag of the tick under way"),
		Map.entry("Alto#KIT_FAILED,goldEquipAsks,goldEquipToldAt,spareSkipSaidAt,shieldsSeen,shieldLow",
			"reset by Obtain.start (Alto.kitReset) for every order"),
		Map.entry("Alto#storeTask", "reset by Obtain.start (Alto.storeForget) for every order"),
		Map.entry("Alto#giveBackTask", "reset by Obtain.start (Alto.giveBackForget) for every order"),
		Map.entry("Alto#packTask,brewTask,portalTask",
			"the autopilot's task of the pass, the brew or the portal at home: set as that step begins, read for its outcome as it ends"),
		Map.entry("Alto#KEEP", "a constant table (the scan sees an array store beside a read of it)"),
		Map.entry("Alto#orderDanger", "set by Obtain.start for every order"),
		Map.entry("ObtainRoute#on,overworld,through,phase,furnaceHeld,TRIED,FAILED,goldSpent,goldStopped,goldPassSaid,goldPicksWorn,"
			+ "slimeSpent,topUpDone,topUpSaid,topUpAt",
			"reset by Obtain.start (ObtainRoute.reset) for every order"),
		Map.entry("ObtainSafe$Dry#GAVE_UP", "the dry cells given up, cleared by Obtain.start (ObtainSafe.forget) for every order"),
		Map.entry("ObtainChance#read,table", "the success table, read once from the jar"),
		Map.entry("ObtainSteps#KINDS", "the ids each general name stands for, from the registry and the autopilot's catalogue: a table filled at first use"),
		Map.entry("ObtainSteps#mealSince,mealSeen", "a clock of a few seconds: the meal under way, a new one after a second unseen"),
		Map.entry("ObtainRoute#goldOrder", "a count of orders, read only against the count at the start of a gold try"),
		Map.entry("Alto#present,up,holder,told,toldWait,toldSince,delegated,seenUp,gone,gateOpen,shuts,lastDoing,doingLook,scaledFor,"
			+ "memoriesIn",
			"whether the autopilot is there and holds the buddy now: the link to it, not knowledge of the world"),
		Map.entry("Alto#savedBoats,savedFreeLook,savedBucketFall,savedAvoid,savedBlast,savedInv,savedInvStill,savedImportant",
			"the player's own settings, kept while the autopilot holds the buddy and given back"),
		Map.entry("Alto#wishing,wishedAt,wishedBag,saidStart,saidEnd", "the take-along wish of the order under way"),
		Map.entry("Alto#hungrySince", "since when the buddy is hungry now: the body, not the world"),
		Map.entry("Obtain#flee", "the flight under way, a few seconds; it ends with no foe in sight"),
		Map.entry("ObtainKit#AS_IT_COMES,IRON_UP,STONE_UP", "a constant table (the scan sees an array store beside a read of it)"),
		Map.entry("ObtainKit#sopranoBrews", "whether the autopilot brews, set when it comes up"),
		Map.entry("ObtainPlan#SPECIALS", "the planner's special ways, a table built once"),
		Map.entry("Obtain#homeFirst,homeFirstTries,homeFirstTyped,homeFirstHere,homeFirstBest,homeFirstTryBest,homeFirstStill,homeFirstTryStill",
			"the way home first of an asked order, reset by Obtain.start"),
		Map.entry("Obtain#asked", "the order under way was asked (where its goods go at done), reset by Obtain.start and at done"),
		Map.entry("ObtainAsk#pending,told,starting", "the order asked and waiting for a yes, and the askers to tell of the order under "
			+ "way and the one a yes starts: what a player said, not knowledge of the world"),
		Map.entry("ObtainAsk#OUTBOX,PUMPING,heldSince", "the whisper lines not sent yet and their pump: what a player is to hear, not "
			+ "knowledge of the world"),
		Map.entry("ObtainAsk#DIAMOND_PICK", "whether the planner's way to an item takes a diamond pickaxe: a table of the game's data, filled at first use"),
		Map.entry("Obtain#leavePending,leaveSaid", "the leave at home of the order under way (costly things), reset by Obtain.start"),
		Map.entry("Alto#leaveTask", "the leave at home under way or last run, for its outcome; forgotten by Obtain.start (Alto.leaveForget)"),
		Map.entry("ObtainCostly#WORDS", "a constant table of the words that name the costly things"),
		Map.entry("ObtainCostly#order", "the order under way's own choice of the costly things, set by Obtain.start and cleared at its end"));

	private static Set<String> allowed() {
		Set<String> out = new HashSet<>();
		for (String k : ALLOWED.keySet()) {
			int hash = k.indexOf('#');
			for (String f : k.substring(hash + 1).split(",")) out.add(C + k.substring(0, hash + 1) + f);
		}
		return out;
	}

	private static Set<String> registered() {
		Set<String> out = new HashSet<>();
		for (RunMemories.Memory m : RunMemories.ALL) out.addAll(List.of(m.fields()));
		return out;
	}

	private static Set<String> found() throws Exception {
		Path root = Path.of(Obtain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		return StateStatics.scan(root, "net.milenco.buddy.client",
			n -> n.startsWith("Obtain") || n.startsWith("Alto.") || n.startsWith("Alto$") || n.startsWith("Failures"),
			RunMemoriesGuardTest.class.getClassLoader());
	}

	@Test
	void everyStateStaticIsRegisteredOrAllowed() throws Exception {
		Set<String> reg = registered(), ok = allowed();
		List<String> missing = new ArrayList<>();
		for (String f : found()) if (!reg.contains(f) && !ok.contains(f)) missing.add(f);
		if (!missing.isEmpty()) fail(missing.size() + " static(s) can hold state between orders and are neither in RunMemories "
			+ "nor allowed with a reason:\n" + String.join("\n", missing));
	}

	/** A registration or an allowed name is a static that is there: a rename leaves no stale name behind. */
	@Test
	void everyNamedFieldExists() {
		List<String> names = new ArrayList<>(registered());
		names.addAll(allowed());
		List<String> gone = new ArrayList<>();
		for (String n : names) {
			try {
				Class<?> c = Class.forName(n.substring(0, n.indexOf('#')), false, getClass().getClassLoader());
				if (!Modifier.isStatic(c.getDeclaredField(n.substring(n.indexOf('#') + 1)).getModifiers())) gone.add(n + " (not static)");
			} catch (ClassNotFoundException | NoSuchFieldException e) {
				gone.add(n);
			}
		}
		if (!gone.isEmpty()) fail("named but not found:\n" + String.join("\n", gone));
	}

	@Test
	void everyMemoryHasAName() {
		Set<String> names = new HashSet<>();
		for (RunMemories.Memory m : RunMemories.ALL) if (!names.add(m.name())) fail("twice: " + m.name());
	}
}
