package app.jobersi10.cameracompanion

/** Everything that can have its own button beside the live view. */
enum class CameraButton {
    Follow, Lock, FullScreen, Monitor, Look, Takes, Shortcuts, More, Accessories, Gimbal, Center, Phone, RecordMove, Focus, Fit;

    /** Without this one, the buttons could no longer be arranged. */
    val isNeeded get() = this == More
}

enum class ButtonPlace(val room: Int) { Top(3), Bar(6), Side(1) }

/** Where the buttons are that somebody chose, each at most once. */
data class ButtonLayout(val top: List<CameraButton>, val bar: List<CameraButton>, val side: List<CameraButton>) {
    fun of(place: ButtonPlace) = when (place) {
        ButtonPlace.Top -> top
        ButtonPlace.Bar -> bar
        ButtonPlace.Side -> side
    }

    val unused get() = CameraButton.entries - (top + bar + side).toSet()

    private fun with(place: ButtonPlace, buttons: List<CameraButton>) = when (place) {
        ButtonPlace.Top -> copy(top = buttons)
        ButtonPlace.Bar -> copy(bar = buttons)
        ButtonPlace.Side -> copy(side = buttons)
    }

    private fun placeOf(button: CameraButton) = ButtonPlace.entries.firstOrNull { button in of(it) }

    /** One step earlier or later. At the end of its place it goes on into the next one, and changes with the button there if that is full. */
    fun move(button: CameraButton, isLater: Boolean): ButtonLayout {
        val place = placeOf(button) ?: return this
        val buttons = of(place)
        val index = buttons.indexOf(button)
        val next = index + if (isLater) 1 else -1
        if (next in buttons.indices) return with(place, buttons.toMutableList().apply { add(next, removeAt(index)) })
        val other = ButtonPlace.entries.getOrNull(place.ordinal + if (isLater) 1 else -1) ?: return this
        val there = of(other)
        val swapped = if (there.size < other.room) null else if (isLater) there.first() else there.last()
        val left = there - setOfNotNull(swapped)
        val stay = buttons - button
        return with(other, if (isLater) listOf(button) + left else left + button).with(place, if (swapped == null) stay else if (isLater) stay + swapped else listOf(swapped) + stay)
    }

    fun canMove(button: CameraButton, isLater: Boolean) = move(button, isLater) != this

    fun remove(button: CameraButton) = placeOf(button)?.takeIf { !button.isNeeded }?.let { with(it, of(it) - button) } ?: this

    val hasRoom get() = ButtonPlace.entries.any { of(it).size < it.room }

    /** Goes where there is room, first below the picture. */
    fun add(button: CameraButton): ButtonLayout {
        if (placeOf(button) != null) return this
        val place = listOf(ButtonPlace.Bar, ButtonPlace.Top, ButtonPlace.Side).firstOrNull { of(it).size < it.room } ?: return this
        return with(place, of(place) + button)
    }

    fun toText() = ButtonPlace.entries.joinToString("|") { place -> of(place).joinToString(",") { it.name } }

    companion object {
        val Standard = ButtonLayout(
            listOf(CameraButton.Follow, CameraButton.Lock, CameraButton.FullScreen),
            listOf(CameraButton.Monitor, CameraButton.Look, CameraButton.Takes, CameraButton.Shortcuts, CameraButton.More),
            listOf(CameraButton.Accessories),
        )

        /** Leaves out what this version does not know, and never loses the button that is needed. */
        fun of(text: String?): ButtonLayout {
            val parts = text?.split("|")?.takeIf { it.size == ButtonPlace.entries.size } ?: return Standard
            val seen = mutableSetOf<CameraButton>()
            val (top, bar, side) = parts.zip(ButtonPlace.entries) { part, place ->
                part.split(",").mapNotNull { name -> CameraButton.entries.firstOrNull { it.name == name } }.filter(seen::add).take(place.room)
            }
            val layout = ButtonLayout(top, bar, side)
            return if (CameraButton.More in top + bar + side) layout else layout.copy(bar = bar.take(ButtonPlace.Bar.room - 1) + CameraButton.More)
        }
    }
}
