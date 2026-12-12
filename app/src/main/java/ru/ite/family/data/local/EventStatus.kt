package ru.ite.family.data.local

/**
 * Статус события. В БД и на сервере он остаётся строкой (совместимость с API),
 * но в коде — enum: опечатка в `"canceled"` иначе не ловится компилятором.
 */
enum class EventStatus(val value: String) {
    PLANNED("planned"),
    DONE("done"),
    CANCELLED("cancelled"),
    ;

    companion object {
        fun from(raw: String?): EventStatus =
            entries.firstOrNull { it.value == raw } ?: PLANNED
    }
}

val EventEntity.eventStatus: EventStatus get() = EventStatus.from(status)
