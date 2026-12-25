package com.corewatch.companion.train

/** One part of a guided workout. */
class Step(val name: String, val seconds: Int, val rest: Boolean = false, val hint: String = "")

/** A workout the app leads through step by step. [sport] is what the watch records it as. */
class Routine(val id: String, val name: String, val group: String, val level: String, val sport: Int, val steps: List<Step>) {
    val minutes: Int get() = (steps.sumOf { it.seconds } + 30) / 60
}

/** Where a running timer is. */
class Position(val index: Int, val left: Int, val done: Boolean)

object Timer {
    /** The step after [elapsed] seconds and the seconds left in it. */
    fun at(steps: List<Step>, elapsed: Int): Position {
        var t = elapsed
        steps.forEachIndexed { i, s -> if (t < s.seconds) return Position(i, s.seconds - t, false); t -= s.seconds }
        return Position(steps.lastIndex, 0, true)
    }

    /** Seconds from the start until step [index] begins. */
    fun startOf(steps: List<Step>, index: Int): Int = steps.take(index.coerceAtLeast(0)).sumOf { it.seconds }

    fun intervals(work: Int, rest: Int, rounds: Int): List<Step> = buildList {
        add(Step("Get ready", 10, rest = true))
        repeat(rounds) { r ->
            add(Step("Work ${r + 1} of $rounds", work))
            if (r < rounds - 1) add(Step("Rest", rest, rest = true))
        }
    }
}

object Routines {
    private fun circuit(rounds: Int, work: Int, rest: Int, vararg moves: Pair<String, String>) = buildList {
        add(Step("Get ready", 10, rest = true, hint = moves.first().first))
        repeat(rounds) { r ->
            moves.forEachIndexed { i, (name, hint) ->
                add(Step(name, work, hint = hint))
                val last = r == rounds - 1 && i == moves.lastIndex
                if (!last && rest > 0) add(Step("Rest", rest, rest = true, hint = "Next: " + if (i < moves.lastIndex) moves[i + 1].first else moves[0].first))
            }
        }
    }

    private fun flow(seconds: Int, vararg moves: Pair<String, String>) = moves.map { (n, h) -> Step(n, seconds, hint = h) }

    private val squat = "Squats" to "Feet shoulder-wide, sit back, chest up"
    private val lunge = "Lunges" to "Change legs, front knee above the ankle"
    private val pushUp = "Push-ups" to "On your knees if that's easier"
    private val plank = "Plank" to "Straight line from head to heels"
    private val bridge = "Glute bridge" to "Lie on your back and lift your hips"
    private val jacks = "Jumping jacks" to "Step out sideways instead for low impact"
    private val climber = "Mountain climbers" to "Hands under the shoulders, knees to the chest"
    private val knees = "High knees" to "March on the spot for low impact"
    private val dips = "Chair dips" to "Hands on a steady chair, elbows back"
    private val superman = "Superman" to "Lie face down, lift arms and legs"

    /** The watch's code for outdoor walking. */
    private const val WALK = 11

    /** Three minutes fast and three easy, five times: raised fitness and leg strength more than steady walking (Nemoto et al. 2007, people around 63). */
    private val fastWalk = buildList {
        add(Step("Easy walk", 300, rest = true, hint = "Warm up"))
        repeat(5) { r ->
            add(Step("Fast walk", 180, hint = "As fast as you can without running"))
            if (r < 4) add(Step("Easy walk", 180, rest = true, hint = "Catch your breath"))
        }
        add(Step("Easy walk", 300, rest = true, hint = "Cool down"))
    }
    private val briskWalk = listOf(Step("Easy walk", 300, rest = true, hint = "Warm up"), Step("Brisk walk", 1200, hint = "You can talk, but not sing"), Step("Easy walk", 300, rest = true, hint = "Cool down"))

    val all = listOf(
        Routine("walk-brisk", "Brisk half hour", "Walk", "Easy", WALK, briskWalk),
        Routine("walk-fast", "Fast and easy walk", "Walk", "Medium", WALK, fastWalk),
        Routine("morning", "Morning stretch", "Stretch", "Easy", 59, flow(40, "Neck circles" to "Slowly, both ways", "Shoulder rolls" to "Forwards, then backwards", "Side bends" to "One arm over your head", "Forward fold" to "Soft knees, let your head hang", "Cat and cow" to "On hands and knees, round and arch", "Hip circles" to "Hands on your hips", "Calf stretch" to "Hands on the wall, heel down", "Deep breaths" to "In through the nose, out through the mouth")),
        Routine("desk", "Desk break", "Stretch", "Easy", 59, flow(30, "Stand up and reach" to "As tall as you can", "Neck stretch left" to "Ear to the shoulder", "Neck stretch right" to "Ear to the shoulder", "Chest opener" to "Hands behind your back", "Wrist stretch" to "Pull the fingers gently back", "Seated twist" to "Both sides", "Chair squats" to "Touch the seat, stand up", "March on the spot" to "Lift your knees")),
        Routine("evening", "Evening wind-down", "Stretch", "Easy", 59, flow(60, "Child's pose" to "Hips to your heels, arms forward", "Seated forward fold" to "Reach for your feet", "Butterfly" to "Soles together, knees out", "Figure four left" to "Ankle on the other knee", "Figure four right" to "Ankle on the other knee", "Lying twist left" to "Shoulders stay down", "Lying twist right" to "Shoulders stay down", "Legs up the wall" to "Breathe out longer than in")),
        Routine("back", "Back and posture", "Strength", "Easy", 86, circuit(2, 40, 15, "Bird dog" to "Opposite arm and leg", bridge, superman, "Wall angels" to "Back flat on the wall, slide your arms up", "Side plank" to "Change sides halfway")),
        Routine("start", "First bodyweight workout", "Strength", "Easy", 23, circuit(2, 30, 20, squat, pushUp, bridge, plank, "March on the spot" to "Swing your arms")),
        Routine("core", "Core", "Strength", "Medium", 86, circuit(3, 35, 15, plank, "Crunches" to "Lower back stays down", "Dead bug" to "Opposite arm and leg, slowly", "Russian twist" to "Lean back, turn side to side")),
        Routine("legs", "Legs", "Strength", "Medium", 23, circuit(3, 40, 20, squat, lunge, bridge, "Calf raises" to "Slowly up and down")),
        Routine("upper", "Upper body", "Strength", "Medium", 23, circuit(3, 35, 20, pushUp, dips, "Shoulder taps" to "In a plank, touch the other shoulder", superman)),
        Routine("full", "Full body strength", "Strength", "Hard", 23, circuit(3, 45, 20, squat, pushUp, lunge, plank, dips, bridge)),
        Routine("lowimpact", "Low-impact cardio", "Cardio", "Easy", 26, circuit(3, 45, 15, "March on the spot" to "Knees up, swing your arms", "Side steps" to "Wide steps, arms up", "Heel digs" to "Heel forward, reach out", "Knee lifts" to "Hand to the opposite knee", "Step touch" to "Side to side, a little faster")),
        Routine("hiit", "HIIT", "Cardio", "Hard", 104, circuit(3, 30, 15, jacks, squat, climber, knees, "Burpees" to "Step back instead of jumping to make it easier")),
        Routine("yoga", "Yoga flow", "Stretch", "Medium", 22, flow(60, "Mountain pose" to "Stand tall, breathe", "Forward fold" to "Soft knees", "Downward dog" to "Hips high, press the floor away", "Low lunge left" to "Back knee down", "Low lunge right" to "Back knee down", "Warrior two left" to "Arms wide, look forward", "Warrior two right" to "Arms wide, look forward", "Cobra" to "Lift your chest, elbows close", "Child's pose" to "Rest", "Tree pose left" to "Foot below or above the knee", "Tree pose right" to "Foot below or above the knee", "Lying rest" to "Close your eyes")),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: Plans.all.flatMap { it.sessions }.firstOrNull { it.id == id }
}

/** Several weeks of sessions towards a goal. */
class Plan(val id: String, val name: String, val text: String, val perWeek: Int, val sessions: List<Routine>) {
    val weeks get() = (sessions.size + perWeek - 1) / perWeek
}

object Plans {
    private fun walkRun(id: String, n: Int, warm: Int, rounds: Int, run: Int, walk: Int): Routine {
        val steps = buildList {
            add(Step("Brisk walk", warm * 60, rest = true, hint = "Warm up"))
            repeat(rounds) { r ->
                add(Step("Run", run, hint = "Slow enough to talk"))
                if (r < rounds - 1) add(Step("Walk", walk, rest = true, hint = "Catch your breath"))
            }
            add(Step("Easy walk", 300, rest = true, hint = "Cool down"))
        }
        val what = if (rounds == 1) "${run / 60} min run" else "$rounds × ${if (run < 120) "$run s" else "%.0f min".format(run / 60.0)} run"
        return Routine("$id-$n", what, "Run", "", 8, steps)
    }

    /** (rounds, seconds running, seconds walking) for each of the eight weeks. */
    private val RUN_WEEKS = listOf(Triple(8, 60, 90), Triple(6, 90, 120), Triple(5, 150, 120), Triple(4, 240, 120), Triple(3, 420, 150), Triple(2, 720, 180), Triple(1, 1500, 0), Triple(1, 1920, 0))

    val run5k = Plan(
        "run5k", "Run 5 km", "From walking to half an hour of running in 8 weeks, 3 sessions a week. Leave a day between two sessions.", 3,
        RUN_WEEKS.flatMapIndexed { w, (rounds, run, walk) -> (0 until 3).map { s -> walkRun("run5k", w * 3 + s + 1, 5, rounds, run, walk) } },
    )

    private fun rename(r: Routine, id: String) = Routine(id, r.name, r.group, r.level, r.sport, r.steps)
    private fun mix(id: String, vararg names: String) = names.mapIndexed { i, n -> rename(Routines.all.first { it.id == n }, "$id-${i + 1}") }

    val strength by lazy {
        Plan("strength", "Strength basics", "Four weeks to get used to strength training, 3 sessions a week. No equipment needed.", 3, mix("strength", "start", "back", "start", "core", "legs", "upper", "legs", "core", "upper", "full", "core", "full"))
    }
    val flexible by lazy {
        Plan("flexible", "Looser in two weeks", "A short stretch every day for two weeks.", 7, mix("flexible", "morning", "desk", "evening", "morning", "yoga", "desk", "evening", "morning", "yoga", "evening", "desk", "morning", "evening", "yoga"))
    }
    val all by lazy { listOf(run5k, strength, flexible) }
}

/** A way of breathing: seconds in, hold, out, hold. */
class Breathing(val name: String, val text: String, val phases: List<Int>) {
    val cycle get() = phases.sum()

    /** Phase (0 in, 1 hold, 2 out, 3 hold), seconds left in it, and how full the lungs are (0 … 1). */
    fun at(seconds: Double): Triple<Int, Double, Float> {
        var t = seconds % cycle
        phases.forEachIndexed { i, p ->
            if (t < p) return Triple(i, p - t, when (i) { 0 -> (t / p).toFloat(); 1 -> 1f; 2 -> (1 - t / p).toFloat(); else -> 0f })
            t -= p
        }
        return Triple(0, phases[0].toDouble(), 0f)
    }

    companion object {
        val PHASES = listOf("Breathe in", "Hold", "Breathe out", "Hold")
        val all = listOf(
            Breathing("Slow and even", "About six breaths a minute. Calms the heart.", listOf(5, 0, 5, 0)),
            Breathing("Box", "Four equal sides. For a clear head under pressure.", listOf(4, 4, 4, 4)),
            Breathing("4-7-8", "A long breath out. For falling asleep.", listOf(4, 7, 8, 0)),
            Breathing("Wake up", "Longer in than out. For a tired afternoon.", listOf(5, 1, 3, 0)),
        )
    }
}

/** Common foods with rough values per portion: kcal, protein, carbohydrates and fat in grams. */
class Food(val name: String, val kcal: Int, val protein: Int, val carbs: Int, val fat: Int)

object Foods {
    val all = (
        "Rice, cooked (1 cup);205;4;45;0|Biryani, chicken (1 plate);550;28;65;20|Khichuri (1 cup);260;9;42;6|Ruti / chapati (1);105;3;20;2|Paratha (1);260;5;34;12|" +
            "Naan (1);260;9;45;5|Bread (1 slice);80;3;15;1|Oatmeal (1 bowl);160;6;27;3|Muri, puffed rice (1 cup);55;1;13;0|Pasta, cooked (1 cup);220;8;43;1|Noodles, fried (1 plate);430;12;55;18|" +
            "Dal (1 cup);190;12;30;3|Chickpeas (1 cup);270;15;45;4|Egg, boiled;78;6;1;5|Omelette (2 eggs);190;13;2;14|Chicken curry (1 portion);280;27;7;16|Chicken, grilled (100 g);165;31;0;4|" +
            "Beef curry (1 portion);330;27;6;22|Beef, lean (100 g);215;26;0;12|Fish curry (1 portion);230;23;5;13|Fish, grilled (100 g);140;25;0;4|Fried fish (1 piece);220;20;6;13|Shrimp (100 g);100;24;0;0|" +
            "Mixed vegetables (1 cup);110;4;16;4|Potato, boiled (1);130;3;30;0|French fries (medium);340;4;44;16|Salad (1 bowl);60;2;10;1|Shingara / samosa (1);180;4;22;9|Burger;480;25;40;24|Pizza (1 slice);285;12;36;10|" +
            "Milk (1 glass);150;8;12;8|Yoghurt (1 cup);150;9;11;8|Sweet doi (1 cup);230;7;36;7|Cheese (1 slice);80;5;1;7|Butter (1 tsp);35;0;0;4|Banana;105;1;27;0|Apple;95;0;25;0|Mango (1 cup);100;1;25;1|Orange;62;1;15;0|" +
            "Guava;40;1;8;1|Dates (3);200;1;54;0|Papaya (1 cup);60;1;15;0|Peanuts (30 g);170;7;5;14|Almonds (30 g);175;6;6;15|Biscuits (3);150;2;22;6|Chocolate (30 g);160;2;17;9|Roshogolla (1);125;3;26;1|Ice cream (1 scoop);140;2;16;7|" +
            "Tea with milk and sugar;60;1;10;2|Coffee, black;5;0;0;0|Coffee with milk and sugar;75;2;11;3|Soft drink (330 ml);140;0;35;0|Fruit juice (1 glass);115;1;27;0|Protein shake;150;25;6;3"
        ).split('|').map { l -> l.split(';').let { Food(it[0], it[1].toInt(), it[2].toInt(), it[3].toInt(), it[4].toInt()) } }

    fun search(q: String): List<Food> { val w = q.lowercase().split(' ').filter { it.isNotBlank() }; return all.filter { f -> w.all { it in f.name.lowercase() } } }
}

object StrengthMath {
    val EXERCISES = listOf("Bench press", "Squat", "Deadlift", "Shoulder press", "Row", "Lat pulldown", "Biceps curl", "Triceps extension", "Leg press", "Push-up", "Pull-up")

    /** The weight that could be lifted once (Epley). */
    fun oneRep(kg: Double, reps: Int): Double = if (reps <= 1) kg else kg * (1 + reps / 30.0)
}
