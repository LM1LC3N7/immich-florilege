package co.milcent.florilege

/** What today's challenge asks for. */
enum class Quest(
    val goal: Long,
) {
    SORT(30),
    SPACE(50_000_000),
    MONTH(1),
    TIDY(12),
}

/** One small goal for each day, the same all day long. Nothing is said of a day without it. */
data class Challenge(
    val quest: Quest,
    val done: Long,
) {
    val isWon: Boolean get() = done >= quest.goal

    /** 0..1. */
    val progress: Float get() = (done / quest.goal.toFloat()).coerceIn(0f, 1f)

    companion object {
        /** Without the trash, only the sorting can be won. */
        fun of(
            day: Long,
            session: Session,
            hasTrash: Boolean,
        ): Challenge {
            val quest = if (hasTrash) Quest.entries[day.mod(Quest.entries.size)] else Quest.SORT
            val today = session.today(day)
            val done =
                when (quest) {
                    Quest.SORT -> {
                        session.sortedOn(day).toLong()
                    }

                    Quest.SPACE -> {
                        today.sumOf { it.spareBytes ?: 0 }
                    }

                    Quest.MONTH -> {
                        session.months.values
                            .count { it == day }
                            .toLong()
                    }

                    Quest.TIDY -> {
                        today.filter { it.clutter != null }.sumOf { it.spareCount }.toLong()
                    }
                }
            return Challenge(quest, done)
        }
    }
}
