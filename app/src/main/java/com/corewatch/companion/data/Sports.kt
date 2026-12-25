package com.corewatch.companion.data

/** The watch's sport codes (OnWear's FissionEnum SPORT_* constants), used in workout records. */
object Sports {
    private val names: Map<Int, String> = (
        "0=Walk,1=Running,2=Mountaineering,3=Cycling,4=Football,5=Swimming,6=Basketball,7=Workout,8=Outdoor running," +
            "9=Indoor running,10=Fat-burn running,11=Outdoor walking,12=Indoor walking,13=Outdoor cycling,14=Indoor cycling," +
            "15=Free training,16=Fitness training,17=Badminton,18=Volleyball,19=Table tennis,20=Elliptical,21=Rowing machine," +
            "22=Yoga,23=Strength training,24=Cricket,25=Jump rope,26=Aerobic exercise,27=Dancing,28=Tai chi,29=Auto running," +
            "30=Auto walking,31=Indoor walk,32=Step training,33=Horse riding,34=Hockey,35=Indoor cycle,36=Shuttlecock," +
            "37=Boxing,38=Outdoor walk,39=Trail running,40=Skiing,41=Gymnastics,42=Ice hockey,43=Taekwondo,44=VO2max test," +
            "45=Air walker,46=Hiking,47=Tennis,48=Dance,49=Athletics,50=Waist training,51=Karate,52=Cool down,53=Cross training," +
            "54=Pilates,55=CrossFit,56=Functional training,57=Physical training,58=Archery,59=Flexibility,60=Mixed cardio," +
            "61=Latin dance,62=Street dance,63=Kickboxing,64=Barre,66=Martial arts,67=Stairs,68=Handball,69=Baseball,70=Bowling," +
            "81=Golf,86=Core training,87=Skating,89=Aerobics,94=Wrestling,95=Fencing,104=HIIT,106=Treadmill,120=Rock climbing," +
            "125=Marathon,133=Spinning,144=Open water swimming,145=Pool swimming,146=Indoor swimming"
        ).split(',').associate { it.substringBefore('=').toInt() to it.substringAfter('=') }

    private val WALKS = setOf(0, 11, 12, 30, 31, 38)
    fun isWalk(code: Int): Boolean = code in WALKS

    fun name(code: Int): String = names[code] ?: "Workout (type $code)"
}
