package co.milcent.florilege

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.abs
import kotlin.math.sin

/** What a visitor is doing. */
internal class Pose(
    /** Seconds since it arrived, and seconds spent walking: the legs stop with it. */
    val age: Float = 0f,
    val walk: Float = 0f,
    val isResting: Boolean = false,
    /** Seconds since it was touched, or null. */
    val touched: Float? = null,
)

/** Looks to the right. Drawn here rather than in pictures: nothing to load, sharp at any size, and it moves. */
internal fun DrawScope.draw(
    visitor: Visitor,
    pose: Pose,
) {
    val unit = minOf(size.width / visitor.size.width.value, size.height / visitor.size.height.value)
    // In the middle, feet on the ground.
    translate((size.width - visitor.size.width.value * unit) / 2, size.height - visitor.size.height.value * unit) {
        scale(unit, Offset.Zero) {
            when (visitor) {
                Visitor.BUTTERFLY -> {
                    butterfly(pose)
                }

                Visitor.LADYBUG -> {
                    ladybug(pose)
                }

                Visitor.SNAIL -> {
                    snail(pose)
                }

                Visitor.CAT -> {
                    if (pose.isResting || pose.touched != null) sittingCat(pose) else walkingCat(pose)
                }

                Visitor.HEDGEHOG -> {
                    if (pose.touched != null) rolledHedgehog(pose) else hedgehog(pose)
                }

                Visitor.DUCKS -> {
                    ducks(pose)
                }

                Visitor.SWALLOW -> {
                    swallow(pose)
                }

                Visitor.CRAB -> {
                    crab(pose)
                }

                Visitor.SQUIRREL -> {
                    if (pose.isResting ||
                        pose.touched != null
                    ) {
                        sittingSquirrel(pose)
                    } else {
                        runningSquirrel(pose)
                    }
                }

                Visitor.ROBIN -> {
                    robin(pose)
                }

                Visitor.FOX -> {
                    if (pose.isResting || pose.touched != null) sittingFox(pose) else walkingFox(pose)
                }

                Visitor.BALLOON -> {
                    balloon(pose)
                }

                Visitor.OWL -> {
                    if (pose.isResting || pose.touched != null) sittingOwl(pose) else flyingOwl(pose)
                }
            }
        }
    }
}

/** Only the shape, for one that was not met yet. */
internal fun DrawScope.drawShadow(
    visitor: Visitor,
    color: Color,
) = drawIntoCanvas { canvas ->
    canvas.saveLayer(size.toRect(), Paint().apply { colorFilter = ColorFilter.tint(color) })
    draw(visitor, Pose())
    canvas.restore()
}

private val Ink = Color(0xFF4A3A35)
private val Pink = Color(0xFFF2A0A0)

private fun wave(
    time: Float,
    speed: Float,
) = sin(time * speed)

private fun shape(build: Path.() -> Unit) = Path().apply(build)

private fun DrawScope.oval(
    color: Color,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
) = drawOval(color, Offset(x - width / 2, y - height / 2), Size(width, height))

private fun DrawScope.line(
    color: Color,
    from: Offset,
    to: Offset,
    width: Float,
) = drawLine(color, from, to, width, StrokeCap.Round)

/** Swings around the hip. */
private fun DrawScope.leg(
    color: Color,
    x: Float,
    top: Float,
    bottom: Float,
    width: Float,
    swing: Float,
) = line(color, Offset(x, top), Offset(x + swing, bottom - width / 2 - abs(swing) * 0.15f), width)

private fun DrawScope.eye(
    x: Float,
    y: Float,
    radius: Float,
    isClosed: Boolean = false,
) {
    if (isClosed) {
        val lid = Stroke(radius * 0.7f, cap = StrokeCap.Round)
        drawArc(
            Ink,
            190f,
            160f,
            false,
            Offset(x - radius * 1.3f, y - radius),
            Size(radius * 2.6f, radius * 2),
            style = lid,
        )
    } else {
        drawCircle(Ink, radius, Offset(x, y))
        drawCircle(Color.White, radius * 0.35f, Offset(x + radius * 0.3f, y - radius * 0.35f))
    }
}

/** Blinks now and then. */
private val Pose.blinks get() = age % 3.1f > 2.95f

private fun DrawScope.heart(
    x: Float,
    y: Float,
    size: Float,
    alpha: Float,
) {
    val path =
        shape {
            moveTo(x, y + size)
            cubicTo(x - size * 1.7f, y - size * 0.1f, x - size * 0.8f, y - size * 1.2f, x, y - size * 0.35f)
            cubicTo(x + size * 0.8f, y - size * 1.2f, x + size * 1.7f, y - size * 0.1f, x, y + size)
        }
    drawPath(path, Color(0xFFE8596B), alpha.coerceIn(0f, 1f))
}

/** Two of them rise from the head. */
private fun DrawScope.hearts(
    time: Float,
    x: Float,
    y: Float,
) {
    for (index in 0..1) {
        val rise = time - 0.5f * index
        if (rise > 0) heart(x + 9 * index + 2 * wave(rise, 4f), y - 10 * rise, 3.6f, minOf(rise * 4, 2.2f - rise))
    }
}

private fun DrawScope.butterfly(pose: Pose) {
    // At rest it opens and closes slowly.
    val open = if (pose.isResting) 0.75f + 0.25f * wave(pose.age, 2.5f) else 0.62f + 0.38f * wave(pose.age, 17f)
    val orange = Color(0xFFF29A38)
    rotate(18f, Offset(30f, 32f)) {
        for (side in listOf(-1f, 1f)) {
            scale(side * open, 1f, Offset(30f, 32f)) {
                val upper =
                    shape {
                        moveTo(31f, 30f)
                        cubicTo(34f, 10f, 56f, 4f, 57f, 16f)
                        cubicTo(58f, 28f, 44f, 34f, 31f, 32f)
                    }
                val lower =
                    shape {
                        moveTo(31f, 32f)
                        cubicTo(46f, 32f, 52f, 40f, 47f, 49f)
                        cubicTo(42f, 57f, 32f, 46f, 31f, 34f)
                    }
                drawPath(lower, Color(0xFFF7BC55))
                drawPath(upper, orange)
                drawPath(upper, Ink, style = Stroke(1.6f))
                drawPath(lower, Ink, style = Stroke(1.6f))
                drawCircle(Color(0xFFFFE6B0), 3.6f, Offset(48f, 17f))
                drawCircle(Color(0xFFFFF4DC), 2.2f, Offset(41f, 24f))
                drawCircle(Color(0xFFE5703A), 2.6f, Offset(42f, 43f))
            }
        }
        line(Ink, Offset(30f, 23f), Offset(30f, 44f), 4.2f)
        drawCircle(Ink, 3.4f, Offset(30f, 21f))
        for (side in listOf(-1f, 1f)) {
            line(Ink, Offset(30f, 20f), Offset(30f + 6 * side, 9f), 1.2f)
            drawCircle(Ink, 1.4f, Offset(30f + 6 * side, 9f))
        }
    }
}

private fun DrawScope.ladybug(pose: Pose) {
    val red = Color(0xFFDD3B32)
    val isFlying = pose.touched != null
    if (!isFlying) {
        listOf(18f, 27f, 36f).forEachIndexed { index, x ->
            leg(Ink, x, 38f, 47f, 2.4f, 3 * wave(pose.walk + index, 14f))
        }
    }
    drawCircle(Ink, 7.5f, Offset(43f, 34f))
    line(Ink, Offset(46f, 28f), Offset(51f, 21f + wave(pose.age, 5f)), 1.4f)
    line(Ink, Offset(43f, 27f), Offset(46f, 19f + wave(pose.age, 5f)), 1.4f)
    drawCircle(Color.White, 2.3f, Offset(46f, 33f))
    drawCircle(Ink, 1.2f, Offset(46.6f, 33f))
    val back =
        shape {
            moveTo(8f, 41f)
            cubicTo(7f, 12f, 40f, 12f, 41f, 41f)
            close()
        }
    if (isFlying) {
        oval(Color(0xCCDDE8F2), 18f, 24f + 5 * wave(pose.age, 45f), 34f, 11f)
        oval(Ink, 25f, 37f, 30f, 9f)
        rotate(-38f, Offset(37f, 28f)) { spotted(back, red) }
    } else {
        spotted(back, red)
        line(Ink, Offset(25f, 20f), Offset(25f, 40f), 1f)
    }
}

private fun DrawScope.spotted(
    back: Path,
    red: Color,
) {
    drawPath(back, red)
    for ((x, y) in listOf(16f to 31f, 32f to 31f, 22f to 24f, 25f to 37f)) drawCircle(Ink, 2.7f, Offset(x, y))
    drawArc(
        Color(0x66FFFFFF),
        215f,
        40f,
        false,
        Offset(12f, 23f),
        Size(24f, 28f),
        style = Stroke(2f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.snail(pose: Pose) {
    val skin = Color(0xFFE9C79B)
    // Pulls itself together, then stretches; touched, it hides its eyes for a moment.
    val stretch = 2 * wave(pose.walk, 3f)
    val hidden = pose.touched?.let { (minOf(it * 5, (2.2f - it) * 3)).coerceIn(0f, 1f) } ?: 0f
    val foot =
        shape {
            moveTo(4f - stretch, 55f)
            cubicTo(16f, 46f, 40f, 48f, 52f, 44f)
            cubicTo(56f, 40f, 54f, 30f, 61f, 28f)
            cubicTo(70f, 27f, 72f, 36f, 69f, 43f)
            cubicTo(67f, 51f, 62f, 55f, 54f + stretch, 55f)
            close()
        }
    for ((x, tilt) in listOf(61f to -2f, 67f to 4f)) {
        val top = Offset(x + tilt * (1 - hidden), 29f - 15 * (1 - hidden) + wave(pose.age + x, 2f))
        line(skin, Offset(x, 32f), top, 2.6f)
        drawCircle(Ink, 2.5f, top)
    }
    drawPath(foot, skin)
    drawArc(Ink, 20f, 110f, false, Offset(61f, 34f), Size(7f, 6f), style = Stroke(1.3f, cap = StrokeCap.Round))
    drawCircle(Pink, 2.1f, Offset(60f, 38f), alpha = 0.7f)
    val shell = Offset(31f, 31f)
    drawCircle(Color(0xFFC4793F), 19f, shell)
    drawCircle(Color(0xFFDD9A5B), 15f, shell + Offset(1f, 1f))
    drawCircle(Color(0xFFC4793F), 10.5f, shell + Offset(2f, 2f))
    drawCircle(Color(0xFFE9B47C), 7f, shell + Offset(2.5f, 2.5f))
    drawCircle(Color(0xFFC4793F), 3f, shell + Offset(3f, 3f))
}

private val Ginger = Color(0xFFEE9B4F)
private val GingerDark = Color(0xFFCF7430)
private val Cream = Color(0xFFFFF0DC)

private fun DrawScope.catHead(
    x: Float,
    y: Float,
    isClosed: Boolean,
) = translate(x, y) {
    for (side in listOf(-1f, 1f)) {
        scale(side, 1f, Offset.Zero) {
            drawPath(
                shape {
                    moveTo(3f, -11f)
                    lineTo(13f, -21f)
                    lineTo(15f, -5f)
                    close()
                },
                Ginger,
            )
            drawPath(
                shape {
                    moveTo(7f, -12f)
                    lineTo(12f, -17f)
                    lineTo(13f, -8f)
                    close()
                },
                Pink,
            )
        }
    }
    oval(Ginger, 0f, 0f, 32f, 27f)
    for (stripe in listOf(-5f, 0f, 5f)) line(GingerDark, Offset(stripe, -12f), Offset(stripe * 0.8f, -7f), 2f)
    oval(Cream, 0f, 6f, 17f, 12f)
    eye(-7f, -1f, 2.5f, isClosed)
    eye(7f, -1f, 2.5f, isClosed)
    drawPath(
        shape {
            moveTo(-2f, 3f)
            lineTo(2f, 3f)
            lineTo(0f, 5.4f)
            close()
        },
        Color(0xFFE07A7A),
    )
    val mouth = Stroke(1.2f, cap = StrokeCap.Round)
    drawArc(Ink, 10f, 150f, false, Offset(-4.4f, 3.6f), Size(4.4f, 4.4f), style = mouth)
    drawArc(Ink, 20f, 150f, false, Offset(0f, 3.6f), Size(4.4f, 4.4f), style = mouth)
    for (side in listOf(-1f, 1f)) {
        for (tilt in listOf(-1.5f, 1.5f)) {
            line(Cream, Offset(9f * side, 5f + tilt / 2), Offset(20f * side, 4f + tilt * 2), 0.9f)
        }
    }
}

private fun DrawScope.walkingCat(pose: Pose) {
    val step = 6 * wave(pose.walk, 7f)
    val bob = abs(wave(pose.walk, 7f))
    leg(GingerDark, 30f, 58f, 79f, 7f, -step)
    leg(GingerDark, 62f, 58f, 79f, 7f, step)
    val tail =
        shape {
            moveTo(22f, 50f)
            cubicTo(4f, 48f, 14f + 3 * wave(pose.age, 3f), 26f, 5f + 4 * wave(pose.age, 3f), 18f)
        }
    drawPath(tail, Ginger, style = Stroke(6.5f, cap = StrokeCap.Round))
    drawRoundRect(Ginger, Offset(18f, 40f - bob), Size(54f, 25f), CornerRadius(13f))
    for (x in listOf(32f, 41f, 50f)) line(GingerDark, Offset(x, 41f - bob), Offset(x - 1, 48f - bob), 3f)
    leg(Ginger, 26f, 58f, 80f, 7.5f, step)
    leg(Ginger, 66f, 58f, 80f, 7.5f, -step)
    catHead(74f, 34f - bob, pose.blinks)
}

private fun DrawScope.sittingCat(pose: Pose) {
    val tail =
        shape {
            moveTo(34f, 74f)
            cubicTo(14f, 78f, 10f, 62f, 14f + 5 * wave(pose.age, 2.5f), 52f)
        }
    drawPath(tail, Ginger, style = Stroke(6.5f, cap = StrokeCap.Round))
    drawPath(
        shape {
            moveTo(54f, 36f)
            cubicTo(38f, 40f, 26f, 60f, 30f, 80f)
            lineTo(70f, 80f)
            cubicTo(72f, 62f, 70f, 44f, 64f, 36f)
            close()
        },
        Ginger,
    )
    for (y in listOf(54f, 61f, 68f)) line(GingerDark, Offset(33f, y), Offset(40f, y + 1), 3f)
    oval(Cream, 61f, 56f, 13f, 20f)
    leg(Ginger, 58f, 58f, 80f, 7.5f, 0f)
    leg(Ginger, 67f, 58f, 80f, 7.5f, 0f)
    line(GingerDark, Offset(62.5f, 66f), Offset(62.5f, 78f), 1f)
    val purr = if (pose.touched != null) 0.5f * wave(pose.age, 40f) else 0f
    catHead(62f + purr, 32f, isClosed = pose.touched != null || pose.blinks)
    pose.touched?.let { hearts(it, 78f, 24f) }
}

private val Spines = Color(0xFF8A6248)
private val SpinesDark = Color(0xFF64422F)
private val Face = Color(0xFFF3D7B4)

private fun DrawScope.spines(
    center: Offset,
    radius: Float,
    from: Int,
    to: Int,
) {
    for ((ring, color) in listOf(1f to SpinesDark, 0.72f to Spines, 0.44f to SpinesDark)) {
        for (angle in from..to step 15) {
            rotate(angle + 30 * ring, center) {
                drawPath(
                    shape {
                        moveTo(center.x + radius * ring * 0.72f, center.y - 4)
                        lineTo(center.x + radius * ring * 1.12f, center.y)
                        lineTo(center.x + radius * ring * 0.72f, center.y + 4)
                        close()
                    },
                    color,
                )
            }
        }
    }
}

private fun DrawScope.hedgehog(pose: Pose) {
    val step = 3 * wave(pose.walk, 11f)
    val bob = 0.8f * abs(wave(pose.walk, 11f))
    leg(SpinesDark, 26f, 44f, 53f, 5f, -step)
    leg(SpinesDark, 50f, 44f, 53f, 5f, step)
    translate(0f, -bob) {
        drawPath(
            shape {
                moveTo(42f, 24f)
                cubicTo(56f, 22f, 62f, 34f, 73f, 39f)
                cubicTo(72f, 48f, 56f, 50f, 40f, 49f)
                close()
            },
            Face,
        )
        drawArc(Spines, 175f, 190f, true, Offset(8f, 9f), Size(48f, 60f))
        spines(Offset(32f, 38f), 29f, 165, 330)
        oval(Face, 33f, 45f, 42f, 10f)
        drawCircle(Face, 5f, Offset(50f, 27f))
        drawCircle(Pink, 2.6f, Offset(50f, 27.5f))
        eye(59f, 35f, 2.3f, pose.blinks)
        // Sniffs around while it rests.
        val nose = if (pose.isResting) wave(pose.age, 12f) else 0f
        drawCircle(Ink, 3f, Offset(73f, 38f + nose))
        drawCircle(Pink, 2.6f, Offset(58f, 42f), alpha = 0.7f)
        drawArc(Ink, 30f, 90f, false, Offset(62f, 39f), Size(7f, 5f), style = Stroke(1.2f, cap = StrokeCap.Round))
    }
    leg(Face, 30f, 46f, 54f, 5f, step)
    leg(Face, 46f, 46f, 54f, 5f, -step)
}

/** Rocks a little; one eye looks whether all is well. */
private fun DrawScope.rolledHedgehog(pose: Pose) {
    val time = pose.touched ?: 0f
    val center = Offset(38f, 30f)
    rotate(9 * wave(time, 6f) * (1 - time / 2.4f), Offset(38f, 54f)) {
        drawCircle(Spines, 19f, center)
        spines(center, 25f, 0, 345)
        oval(Face, 43f, 35f, 17f, 14f)
        drawCircle(Ink, 2.4f, Offset(50f, 38f))
        eye(43f, 34f, 2.1f, isClosed = time < 1.1f)
    }
}

private fun DrawScope.ducks(pose: Pose) {
    // Each one a little after the one before.
    for (index in 0..2) duck(pose, 2f + 32 * index, 0.52f, Color(0xFFFFD75A), Color(0xFFF2BC36), index + 1)
    duck(pose, 104f, 1f, Color(0xFFFFFDF6), Color(0xFFE3DCCB), 0)
}

private fun DrawScope.duck(
    pose: Pose,
    x: Float,
    height: Float,
    color: Color,
    dark: Color,
    rank: Int,
) = translate(x, 68f * (1 - height)) {
    val pace = if (rank == 0) 7f else 11f
    val time = pose.walk + rank * 0.13f
    // Touched, they hop one after the other.
    val hop = pose.touched?.let { maxOf(0f, sin((it - 0.12f * rank) * 9)) * maxOf(0f, 1 - it / 1.6f) } ?: 0f
    scale(height, Offset.Zero) {
        translate(0f, -9 * hop) {
            val orange = Color(0xFFF08A2C)
            for ((side, hip) in listOf(1f to 34f, -1f to 27f)) {
                val foot = hip + side * 5 * wave(time, pace)
                line(orange, Offset(hip, 52f), Offset(foot, 65f), 3f)
                line(orange, Offset(foot, 66f), Offset(foot + 6, 66f), 3f)
            }
            rotate(3 * wave(time, pace), Offset(30f, 60f)) {
                drawPath(
                    shape {
                        moveTo(2f, 30f)
                        cubicTo(8f, 38f, 24f, 34f, 40f, 32f)
                        cubicTo(58f, 34f, 56f, 57f, 34f, 58f)
                        cubicTo(14f, 58f, 4f, 48f, 2f, 30f)
                    },
                    color,
                )
                line(color, Offset(46f, 38f), Offset(48f, 20f), 12f)
                drawCircle(color, 11f, Offset(49f, 14f))
                drawPath(
                    shape {
                        moveTo(14f, 40f)
                        cubicTo(24f, 36f, 38f, 38f, 38f, 44f)
                        cubicTo(34f, 53f, 20f, 52f, 14f, 40f)
                    },
                    dark,
                )
                val beak = if (hop > 0.2f) 3f else 0f
                line(orange, Offset(59f, 15f - beak / 2), Offset(67f, 16f - beak), 4.4f)
                if (beak > 0) line(orange, Offset(59f, 18f), Offset(65f, 20f), 3f)
                eye(52f, 11f, 2.2f + 0.8f * (1 - height), pose.blinks)
                if (rank > 0) drawCircle(Pink, 3f, Offset(47f, 18f), alpha = 0.7f)
            }
        }
    }
}

/** Glides, and beats its wings now and then. */
private fun DrawScope.swallow(pose: Pose) {
    val blue = Color(0xFF34507C)
    val light = Color(0xFF4F6FA3)
    val isBeating = pose.touched != null || pose.age % 1.6f < 0.8f
    val beat = if (isBeating) wave(pose.age, 16f) else 0.6f
    val up = 1 - (1 - beat) * 0.75f
    val far =
        shape {
            moveTo(38f, 31f)
            cubicTo(38f, 31f - 14 * up, 48f, 31f - 24 * up, 60f, 31f - 27 * up)
            cubicTo(56f, 31f - 16 * up, 54f, 30f, 50f, 33f)
            close()
        }
    drawPath(far, light)
    // Two long feathers, as only they have.
    drawPath(
        shape {
            moveTo(28f, 30f)
            cubicTo(18f, 28f, 10f, 24f, 1f, 17f)
            cubicTo(8f, 27f, 13f, 30f, 17f, 33f)
            cubicTo(12f, 34f, 7f, 36f, 2f, 41f)
            cubicTo(13f, 40f, 22f, 39f, 30f, 37f)
            close()
        },
        blue,
    )
    drawPath(
        shape {
            moveTo(24f, 32f)
            cubicTo(34f, 24f, 50f, 23f, 61f, 25f)
            cubicTo(70f, 26f, 71f, 35f, 64f, 38f)
            cubicTo(50f, 44f, 34f, 42f, 24f, 35f)
            close()
        },
        blue,
    )
    drawPath(
        shape {
            moveTo(30f, 37f)
            cubicTo(42f, 38f, 54f, 37f, 65f, 34f)
            cubicTo(66f, 37f, 63f, 39f, 60f, 40f)
            cubicTo(48f, 43f, 38f, 42f, 30f, 37f)
        },
        Color(0xFFFFF6E8),
    )
    oval(Color(0xFFC9562F), 64f, 34f, 9f, 6.4f)
    drawPath(
        shape {
            moveTo(68f, 28f)
            lineTo(76f, 31f)
            lineTo(68f, 33f)
            close()
        },
        Ink,
    )
    drawCircle(Color.White, 2.7f, Offset(63f, 28.6f))
    eye(63.4f, 28.6f, 2f, pose.blinks)
    drawPath(
        shape {
            moveTo(52f, 30f)
            cubicTo(48f, 30f - 16 * up, 36f, 30f - 26 * up, 18f, 30f - 28 * up)
            cubicTo(24f, 30f - 14 * up, 30f, 31f, 36f, 35f)
            cubicTo(43f, 37f, 50f, 35f, 52f, 30f)
        },
        Color(0xFF28406A),
    )
}

/** Always looks at whoever looks at it: it walks sideways. */
private fun DrawScope.crab(pose: Pose) {
    val red = Color(0xFFE2603F)
    val dark = Color(0xFFC8492F)
    val bob = abs(wave(pose.walk, 9f))
    val feet = listOf(Offset(9f, 50f), Offset(17f, 56f), Offset(28f, 56.5f))
    val hips = listOf(Offset(24f, 40f), Offset(28f, 45f), Offset(34f, 48f))
    for (side in listOf(-1f, 1f)) {
        for (index in feet.indices) {
            val lift = maxOf(0f, wave(pose.walk * 9 + index * 2 + side, 1f)) * if (pose.walk > 0) 3 else 0
            val step = 2 * wave(pose.walk * 9 + index * 2 + side + 1.5f, 1f) * if (pose.isResting) 0 else 1
            val foot = feet[index]
            val x = if (side < 0) foot.x else 88 - foot.x
            val hip = if (side < 0) hips[index].x else 88 - hips[index].x
            line(dark, Offset(hip, hips[index].y - bob), Offset(x + step, foot.y - lift), 3.4f)
        }
    }
    // Touched, it claps its claws.
    val clap = pose.touched?.let { abs(wave(it, 9f)) } ?: 0f
    val shake = if (pose.isResting) wave(pose.age, 4f) else 0f
    translate(0f, -bob) {
        for (side in listOf(-1f, 1f)) {
            scale(side, 1f, Offset(44f, 0f)) {
                val arm =
                    shape {
                        moveTo(64f, 34f)
                        quadraticTo(76f, 32f, 75f, 21f)
                    }
                drawPath(arm, red, style = Stroke(5f, cap = StrokeCap.Round))
                rotate(6 * shake, Offset(75f, 22f)) {
                    for (half in listOf(-1f, 1f)) {
                        rotate(half * (4 - 16 * clap), Offset(75f, 22f)) {
                            drawPath(
                                shape {
                                    moveTo(75f, 24f)
                                    cubicTo(75f + 11 * half, 23f, 75f + 13 * half, 10f, 75f + 5 * half, 3f)
                                    lineTo(75f, 13f)
                                    close()
                                },
                                red,
                            )
                        }
                    }
                }
            }
        }
        line(red, Offset(37f, 28f), Offset(36f, 16f), 3f)
        line(red, Offset(51f, 28f), Offset(52f, 16f), 3f)
        oval(red, 44f, 37f, 48f, 30f)
        drawArc(
            Color(0x66FFFFFF),
            200f,
            60f,
            false,
            Offset(26f, 25.5f),
            Size(36f, 22f),
            style = Stroke(2.2f, cap = StrokeCap.Round),
        )
        for (x in listOf(36f, 52f)) {
            drawCircle(Color.White, 5.5f, Offset(x, 14f))
            eye(x + 1, 14.5f, 2.8f, pose.blinks)
        }
        drawArc(Ink, 25f, 130f, false, Offset(37f, 34f), Size(14f, 9f), style = Stroke(1.6f, cap = StrokeCap.Round))
        for (x in listOf(31f, 57f)) drawCircle(Color(0xFFFFB199), 3f, Offset(x, 38f), alpha = 0.8f)
    }
}

private val Fur = Color(0xFFCE7436)
private val FurDark = Color(0xFFB9622B)

private fun DrawScope.squirrelHead(
    x: Float,
    y: Float,
    isClosed: Boolean,
) = translate(x, y) {
    drawPath(
        shape {
            moveTo(-11f, -7f)
            lineTo(-13f, -23f)
            lineTo(-2f, -13f)
            close()
        },
        FurDark,
    )
    drawPath(
        shape {
            moveTo(1f, -12f)
            lineTo(6f, -24f)
            lineTo(10f, -8f)
            close()
        },
        Fur,
    )
    oval(Fur, 0f, 0f, 31f, 27f)
    oval(Cream, 7f, 5.5f, 17f, 13f)
    drawCircle(Ink, 2.3f, Offset(15f, 2f))
    eye(3f, -3f, 2.8f, isClosed)
    drawCircle(Pink, 2.6f, Offset(-1f, 6f), alpha = 0.8f)
    drawArc(Ink, 30f, 110f, false, Offset(7f, 4f), Size(7f, 5f), style = Stroke(1.3f, cap = StrokeCap.Round))
}

/** Sits up with an acorn, and nibbles it when it is touched. */
private fun DrawScope.sittingSquirrel(pose: Pose) {
    rotate(2 * wave(pose.age, 2.5f), Offset(36f, 74f)) {
        drawPath(
            shape {
                moveTo(34f, 78f)
                cubicTo(10f, 78f, 2f, 60f, 8f, 44f)
                cubicTo(12f, 33f, 20f, 32f, 18f, 22f)
                cubicTo(17f, 12f, 27f, 4f, 36f, 9f)
                cubicTo(47f, 16f, 43f, 31f, 38f, 40f)
                cubicTo(34f, 48f, 36f, 58f, 42f, 64f)
                close()
            },
            FurDark,
        )
        val stripe =
            shape {
                moveTo(28f, 66f)
                cubicTo(17f, 58f, 17f, 48f, 23f, 39f)
                cubicTo(28f, 31f, 30f, 26f, 29f, 20f)
            }
        drawPath(stripe, Color(0xFFE0934F), style = Stroke(7f, cap = StrokeCap.Round))
    }
    drawPath(
        shape {
            moveTo(34f, 80f)
            cubicTo(30f, 60f, 40f, 42f, 54f, 40f)
            cubicTo(66f, 42f, 68f, 62f, 64f, 80f)
            close()
        },
        Fur,
    )
    oval(Cream, 58f, 62f, 12f, 30f)
    oval(Fur, 46f, 70f, 24f, 19f)
    line(FurDark, Offset(46f, 78f), Offset(60f, 78f), 4f)
    val nibble = if (pose.touched != null) wave(pose.age, 26f) else 0f
    squirrelHead(60f, 28f + 0.6f * nibble, pose.touched != null || pose.blinks)
    val rise = if (pose.touched != null) minOf(1f, pose.touched * 5) else 0f
    translate(2 * rise, -13 * rise + 0.8f * nibble) {
        oval(Color(0xFFC8923F), 73f, 56f, 11f, 14f)
        drawArc(Color(0xFF7A5230), 180f, 180f, true, Offset(66.5f, 46f), Size(13f, 14f))
        line(Color(0xFF7A5230), Offset(73f, 46f), Offset(74f, 42.5f), 2f)
        line(Fur, Offset(54f, 51f + 9 * rise), Offset(68f, 57f), 6f)
    }
}

/** In leaps, the tail behind. */
private fun DrawScope.runningSquirrel(pose: Pose) {
    val leap = abs(wave(pose.walk, 6f))
    val step = 7 * wave(pose.walk, 12f)
    translate(0f, -7 * leap) {
        leg(FurDark, 40f, 66f, 80f, 6f, -step)
        leg(FurDark, 62f, 64f, 80f, 5.5f, step)
        rotate(-6 * leap, Offset(34f, 62f)) {
            val tail =
                shape {
                    moveTo(36f, 64f)
                    cubicTo(20f, 68f, 14f, 58f, 16f, 48f)
                    cubicTo(17f, 41f, 14f, 37f, 9f, 37f)
                }
            drawPath(tail, FurDark, style = Stroke(16f, cap = StrokeCap.Round))
            drawPath(tail, Color(0xFFE0934F), style = Stroke(6f, cap = StrokeCap.Round))
        }
        drawPath(
            shape {
                moveTo(30f, 66f)
                cubicTo(30f, 48f, 50f, 48f, 68f, 46f)
                cubicTo(74f, 56f, 68f, 68f, 56f, 69f)
                cubicTo(44f, 71f, 32f, 74f, 30f, 66f)
            },
            Fur,
        )
        oval(Cream, 56f, 66.5f, 20f, 5f)
        leg(Fur, 36f, 66f, 80f, 7f, step)
        leg(Fur, 66f, 64f, 80f, 6f, -step)
        translate(72f, 44f) { scale(0.9f, Offset.Zero) { squirrelHead(0f, 0f, pose.blinks) } }
    }
}

/** In small hops; touched, it sings. */
private fun DrawScope.robin(pose: Pose) {
    val brown = Color(0xFF8F7058)
    val dark = Color(0xFF6F5644)
    val legs = Color(0xFF8A5A3C)
    val hop = if (pose.isResting || pose.touched != null) 0f else 5 * abs(wave(pose.walk, 8f))
    // Looks for a crumb while it rests.
    val bow = if (pose.isResting) 9 * maxOf(0f, wave(pose.age, 3f)) else 0f
    translate(0f, -hop) {
        for (x in listOf(33f, 41f)) {
            line(legs, Offset(x, 46f), Offset(x, 58.5f), 2.2f)
            line(legs, Offset(x, 58.5f), Offset(x + 5, 58.5f), 2.2f)
        }
        rotate(bow, Offset(37f, 48f)) {
            drawPath(
                shape {
                    moveTo(18f, 33f)
                    lineTo(2f, 27f)
                    quadraticTo(1f, 32f, 5f, 35f)
                    lineTo(18f, 42f)
                    close()
                },
                dark,
            )
            oval(brown, 36f, 31f, 44f, 41f)
            drawPath(
                shape {
                    moveTo(22f, 44f)
                    quadraticTo(30f, 53f, 42f, 50.5f)
                    quadraticTo(54f, 47f, 57.5f, 34f)
                    lineTo(40f, 34f)
                    close()
                },
                Color(0xFFFFF3E2),
            )
            drawPath(
                shape {
                    moveTo(44f, 12f)
                    quadraticTo(59f, 15f, 58f, 31f)
                    quadraticTo(57f, 42f, 46f, 43f)
                    quadraticTo(35f, 41f, 36f, 28f)
                    quadraticTo(37f, 17f, 44f, 12f)
                },
                Color(0xFFEE7440),
            )
            drawPath(
                shape {
                    moveTo(15f, 27f)
                    quadraticTo(28f, 22f, 34f, 31f)
                    quadraticTo(33f, 42f, 20f, 41f)
                    quadraticTo(13f, 36f, 15f, 27f)
                },
                dark,
            )
            line(brown, Offset(21f, 35f), Offset(28f, 36f), 1.6f)
            val open = pose.touched?.let { 3 * abs(wave(it, 11f)) } ?: 0f
            val beak = Color(0xFFE0A94A)
            for (half in listOf(-1f, 1f)) {
                drawPath(
                    shape {
                        moveTo(56.5f, 24f + 3 * half)
                        lineTo(66f, 24f + open * half)
                        lineTo(56.5f, 24f)
                        close()
                    },
                    beak,
                )
            }
            eye(49f, 21f, 2.7f, pose.blinks)
            drawCircle(Color(0xFFFFC3A0), 2.5f, Offset(46f, 28f), alpha = 0.8f)
        }
    }
    pose.touched?.let { hearts(it, 60f, 14f) }
}

private val Russet = Color(0xFFE0672E)
private val RussetDark = Color(0xFFB74A1C)
private val Socks = Color(0xFF4E342E)

private fun DrawScope.foxHead(
    x: Float,
    y: Float,
    isClosed: Boolean,
) = translate(x, y) {
    for (ear in listOf(-9f, 5f)) {
        drawPath(
            shape {
                moveTo(ear - 5, -6f)
                lineTo(ear - 1, -23f)
                lineTo(ear + 8, -8f)
                close()
            },
            Socks,
        )
        drawPath(
            shape {
                moveTo(ear - 4, -6f)
                lineTo(ear - 0.5f, -18f)
                lineTo(ear + 7, -7f)
                close()
            },
            Russet,
        )
    }
    // The long muzzle, white below.
    drawPath(
        shape {
            moveTo(-15f, -4f)
            quadraticTo(-10f, -14f, 3f, -12f)
            quadraticTo(13f, -9f, 24f, 4f)
            quadraticTo(22f, 9f, 12f, 9f)
            quadraticTo(-4f, 14f, -13f, 6f)
            close()
        },
        Russet,
    )
    drawPath(
        shape {
            moveTo(-13f, 5f)
            quadraticTo(-4f, 3f, 4f, 3f)
            quadraticTo(12f, 1f, 24f, 4f)
            quadraticTo(22f, 9f, 12f, 9f)
            quadraticTo(-4f, 14f, -13f, 5f)
        },
        Cream,
    )
    drawCircle(Ink, 2.7f, Offset(23.5f, 3.4f))
    eye(4f, -3f, 2.4f, isClosed)
}

private fun DrawScope.foxTail(
    path: Path,
    tip: Path,
) {
    drawPath(path, Russet, style = Stroke(13f, cap = StrokeCap.Round))
    drawPath(tip, Cream, style = Stroke(11f, cap = StrokeCap.Round))
}

private fun DrawScope.walkingFox(pose: Pose) {
    val step = 6 * wave(pose.walk, 8f)
    val bob = abs(wave(pose.walk, 8f))
    val sway = 2.5f * wave(pose.age, 3f)
    foxTail(
        shape {
            moveTo(33f, 45f)
            quadraticTo(22f, 47f, 13f, 41f + sway)
        },
        shape {
            moveTo(11f, 40f + sway)
            lineTo(8f, 38f + sway)
        },
    )
    leg(Socks, 40f, 52f, 72f, 5.5f, -step)
    leg(Socks, 66f, 52f, 72f, 5.5f, step)
    drawPath(
        shape {
            moveTo(30f, 45f - bob)
            quadraticTo(34f, 35f - bob, 50f, 37f - bob)
            quadraticTo(66f, 36f - bob, 78f, 32f - bob)
            quadraticTo(82f, 48f - bob, 70f, 55f - bob)
            quadraticTo(50f, 57f - bob, 38f, 57f - bob)
            quadraticTo(29f, 54f - bob, 30f, 45f - bob)
        },
        Russet,
    )
    leg(RussetDark, 36f, 50f, 60f, 7f, step / 2)
    leg(Socks, 36f + step / 2, 58f, 72f, 5.5f, step / 2)
    leg(RussetDark, 70f, 50f, 60f, 7f, -step / 2)
    leg(Socks, 70f - step / 2, 58f, 72f, 5.5f, -step / 2)
    foxHead(78f, 30f - bob, pose.blinks)
}

/** Sits with its tail around it; touched, it yelps with joy. */
private fun DrawScope.sittingFox(pose: Pose) {
    drawPath(
        shape {
            moveTo(56f, 32f)
            cubicTo(42f, 36f, 32f, 54f, 36f, 72f)
            lineTo(72f, 72f)
            cubicTo(74f, 56f, 74f, 42f, 68f, 34f)
            close()
        },
        Russet,
    )
    oval(Cream, 66f, 49f, 12f, 20f)
    leg(Socks, 60f, 56f, 72f, 6f, 0f)
    leg(Socks, 69f, 56f, 72f, 6f, 0f)
    val sway = 2 * wave(pose.age, 2f)
    foxTail(
        shape {
            moveTo(39f, 63f)
            quadraticTo(20f, 58f + sway, 22f, 65f)
            quadraticTo(26f, 67f, 42f, 65f)
        },
        shape {
            moveTo(46f, 65f)
            lineTo(51f, 65.5f)
        },
    )
    val jump = pose.touched?.let { 2.5f * abs(wave(it, 9f)) } ?: 0f
    foxHead(66f, 27f - jump, pose.blinks)
    pose.touched?.let { hearts(it, 84f, 14f) }
}

/** Its flame lights up now and then, and for as long as it is touched. */
private fun DrawScope.balloon(pose: Pose) {
    val isLit = pose.touched != null || pose.age % 3.5f > 2.6f
    val rope = Color(0xFF8D6E63)
    rotate(2 * wave(pose.age, 1.1f), Offset(42f, 40f)) {
        line(rope, Offset(28f, 76f), Offset(35f, 97f), 1.2f)
        line(rope, Offset(56f, 76f), Offset(49f, 97f), 1.2f)
        if (isLit) {
            val dance = wave(pose.age, 21f)
            oval(Color(0xFFFFB74D), 42f, 87f, 8f, 15f + 2 * dance)
            oval(Color(0xFFFFF3C4), 42f, 89f, 4f, 8f + dance)
        }
        val envelope =
            shape {
                moveTo(29f, 78f)
                cubicTo(18f, 62f, 6f, 54f, 6f, 37f)
                cubicTo(6f, 15f, 22f, 2f, 42f, 2f)
                cubicTo(62f, 2f, 78f, 15f, 78f, 37f)
                cubicTo(78f, 54f, 66f, 62f, 55f, 78f)
                close()
            }
        drawPath(envelope, Color(0xFFE8596B))
        // The gores, narrower towards the edge as on a sphere.
        for ((half, color) in listOf(25f to Color(0xFFFFCF5C), 15f to Color(0xFF5BA8C9), 6f to Color(0xFFFFF3E2))) {
            drawPath(
                shape {
                    moveTo(42f, 2f)
                    cubicTo(42f - half * 1.3f, 14f, 42f - half * 1.3f, 54f, 42f - half * 0.42f, 78f)
                    lineTo(42f + half * 0.42f, 78f)
                    cubicTo(42f + half * 1.3f, 54f, 42f + half * 1.3f, 14f, 42f, 2f)
                    close()
                },
                color,
            )
        }
        if (isLit) drawPath(envelope, Color(0xFFFFE9A8), alpha = 0.25f)
        drawRoundRect(Color(0xFFA9743F), Offset(33f, 97f), Size(18f, 15f), CornerRadius(4f))
        drawRoundRect(Color(0xFF7F5228), Offset(32f, 95.5f), Size(20f, 4.5f), CornerRadius(2f))
        for (y in listOf(104f, 108f)) line(Color(0xFF8C5E32), Offset(35.5f, y), Offset(48.5f, y), 1f)
    }
    pose.touched?.let { hearts(it, 60f, 92f) }
}

private val Feathers = Color(0xFF9A7B5F)
private val FeathersDark = Color(0xFF705742)

private fun DrawScope.owlFace(
    x: Float,
    y: Float,
    isClosed: Boolean,
) = translate(x, y) {
    for (side in listOf(-1f, 1f)) {
        scale(side, 1f, Offset.Zero) {
            drawPath(
                shape {
                    moveTo(6f, -13f)
                    lineTo(17f, -21f)
                    lineTo(17f, -6f)
                    close()
                },
                FeathersDark,
            )
        }
    }
    oval(Feathers, 0f, 0f, 37f, 31f)
    for (eye in listOf(-7.5f, 7.5f)) {
        drawCircle(Cream, 8.6f, Offset(eye, 0f))
        if (isClosed) {
            eye(eye, 0f, 3.6f, isClosed = true)
        } else {
            drawCircle(Color(0xFFF5B83D), 6.2f, Offset(eye, 0f))
            drawCircle(Ink, 3.7f, Offset(eye, 0f))
            drawCircle(Color.White, 1.3f, Offset(eye + 1.3f, -1.4f))
        }
    }
    drawPath(
        shape {
            moveTo(-2.6f, 3.5f)
            lineTo(2.6f, 3.5f)
            lineTo(0f, 9.5f)
            close()
        },
        Color(0xFFE0A94A),
    )
}

private fun DrawScope.flyingOwl(pose: Pose) {
    val beat = wave(pose.walk, 6f)
    drawPath(
        shape {
            moveTo(22f, 44f)
            lineTo(4f, 42f)
            lineTo(6f, 54f)
            lineTo(24f, 54f)
            close()
        },
        FeathersDark,
    )

    fun wing(
        x: Float,
        color: Color,
    ) = drawPath(
        shape {
            moveTo(x + 15, 42f)
            quadraticTo(x + 10, 26f - 20 * beat, x - 6, 22f - 20 * beat)
            quadraticTo(x - 13, 30f - 14 * beat, x - 10, 46f)
            close()
        },
        color,
    )
    wing(46f, FeathersDark)
    oval(Feathers, 38f, 46f, 42f, 26f)
    oval(Cream, 44f, 51f, 24f, 14f)
    wing(34f, Color(0xFF856850))
    owlFace(60f, 40f, pose.blinks)
}

/** Turns its head from one side to the other; touched, it closes its eyes and hoots. */
private fun DrawScope.sittingOwl(pose: Pose) {
    for (x in listOf(37f, 47f)) {
        for (toe in listOf(-3f, 0f, 3f)) line(Color(0xFFE0A94A), Offset(x, 71f), Offset(x + toe, 74.5f), 2f)
    }
    oval(Feathers, 42f, 50f, 38f, 46f)
    oval(Cream, 42f, 55f, 23f, 32f)
    for ((row, y) in listOf(47f, 54f, 61f).withIndex()) {
        for (x in if (row % 2 == 0) listOf(37f, 47f) else listOf(33f, 42f, 51f)) {
            line(Feathers, Offset(x - 2, y), Offset(x, y + 2), 1.5f)
            line(Feathers, Offset(x, y + 2), Offset(x + 2, y), 1.5f)
        }
    }
    oval(FeathersDark, 25f, 52f, 11f, 34f)
    oval(FeathersDark, 59f, 52f, 11f, 34f)
    val hoot = if (pose.touched != null) 1.5f * abs(wave(pose.touched, 6f)) else 0f
    val turn = if (pose.touched == null) 5 * wave(pose.age, 1.3f) else 0f
    owlFace(42f + turn, 25f + hoot, pose.touched != null || pose.blinks)
    pose.touched?.let { hearts(it, 66f, 16f) }
}
