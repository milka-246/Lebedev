package com.warmuptime.app.data

import com.warmuptime.app.net.objects
import com.warmuptime.app.net.optIntOrNull
import org.json.JSONArray
import org.json.JSONObject

data class Exercise(
    val id: Int,
    val title: String,
    val description: String,
    val durationSec: Int,
    val difficulty: String,
) {
    val difficultyTitle: String
        get() = when (difficulty) {
            "easy" -> "лёгкое"
            "medium" -> "среднее"
            "hard" -> "сложное"
            else -> difficulty
        }

    companion object {
        fun fromJson(o: JSONObject) = Exercise(
            id = o.getInt("id"),
            title = o.getString("title"),
            description = o.optString("description"),
            durationSec = o.getInt("duration_sec"),
            difficulty = o.getString("difficulty_level"),
        )
    }
}

data class Workout(
    val id: Int,
    val title: String,
    val type: String,
    val creatorId: Int?,
    val assignedToUserId: Int?,
    val exercises: List<Exercise>,
) {
    val totalSec: Int get() = exercises.sumOf { it.durationSec }
    val fromCoach: Boolean get() = type == "coach_assigned"
    val personal: Boolean get() = assignedToUserId != null

    val sourceTitle: String
        get() = when {
            fromCoach && personal -> "от тренера, лично вам"
            fromCoach -> "шаблон тренера"
            personal -> "подобран системой для вас"
            else -> "системный"
        }

    companion object {
        fun fromJson(o: JSONObject) = Workout(
            id = o.getInt("id"),
            title = o.getString("title"),
            type = o.getString("type"),
            creatorId = o.optIntOrNull("creator_id"),
            assignedToUserId = o.optIntOrNull("assigned_to_user_id"),
            exercises = o.getJSONArray("items").objects()
                .sortedBy { it.getInt("position") }
                .map { Exercise.fromJson(it.getJSONObject("exercise")) },
        )

        fun listFromJson(a: JSONArray) = a.objects().map(::fromJson)
    }
}

/**
 * Какой комплекс предложить в напоминании: сначала персональный от тренера,
 * затем персональный системный, затем общий системный, затем шаблон тренера.
 * Внутри группы комплексы чередуются от напоминания к напоминанию.
 */
fun chooseWorkout(workouts: List<Workout>, rotation: Int): Workout? {
    val groups = listOf<(Workout) -> Boolean>(
        { it.fromCoach && it.personal },
        { !it.fromCoach && it.personal },
        { !it.fromCoach && !it.personal },
        { it.fromCoach && !it.personal },
    )
    for (g in groups) {
        val list = workouts.filter(g)
        if (list.isNotEmpty()) return list[Math.floorMod(rotation, list.size)]
    }
    return null
}
