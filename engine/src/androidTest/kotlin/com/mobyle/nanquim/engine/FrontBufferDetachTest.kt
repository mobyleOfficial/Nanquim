package com.mobyle.nanquim.engine

import android.content.Intent
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mobyle.nanquim.document.layer.DocumentState
import com.mobyle.nanquim.document.layer.addRasterLayer
import com.mobyle.nanquim.document.layer.toEngineLayerTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Leaving the app destroys the canvas's window while the engine may still be drawing strokes
 * straight into its front buffer. The window goes away the way it does in the app: surfaceDestroyed
 * detaches the engine and waits, and surfaceChanged attaches it again. Mali's GLES driver crashed
 * in eglDestroySurface (null dereference) and aborted on the render thread around this.
 */
@RunWith(AndroidJUnit4::class)
class FrontBufferDetachTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun glesSurvivesTheWindowGoingAwayDuringFrontBufferedStrokes() {
        val intent =
            Intent(context, ProbeSurfaceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ProbeSurfaceActivity
        val scratch =
            File(context.cacheDir, "front-buffer-detach-test").apply {
                deleteRecursively()
                mkdirs()
            }
        try {
            val surface = activity.awaitSurface(10)
            assertNotNull("The window has no surface", surface)
            val engine =
                Engine(
                    EngineConfig(
                        memoryBudgetBytes = 256L * 1024 * 1024,
                        scratchDirectory = scratch.absolutePath,
                        renderer = Renderer.Gles,
                    ),
                )
            val attached = Semaphore(0)
            try {
                engine.checkRenderer(Renderer.Gles)
                instrumentation.runOnMainSync { engine.attachSurface(surface!!, activity.surfaceWidth, activity.surfaceHeight) }
                activity.onSurfaceDestroyed = { engine.detachSurface() }
                activity.onSurfaceChanged = { changed, width, height ->
                    engine.attachSurface(changed, width, height)
                    attached.release()
                }
                val state = DocumentState(CANVAS, CANVAS).addRasterLayer("Layer 1").first
                assertNull(engine.openDocument(CANVAS, CANVAS, state.toEngineLayerTree().toString()))
                engine.setCamera(AffineTransform(1.0, 0.0, 0.0, 1.0, 20.0, 20.0))
                Thread.sleep(SETTLE_MILLISECONDS)
                Log.i(TAG, "front buffer supported ${stats(engine).latency?.frontBufferSupported}")
                for (index in 1..ROUNDS) {
                    val shade = (index % 10) / 10f
                    engine.beginStroke(
                        StrokeTool.Paint,
                        1,
                        StrokeStyle(sizePx = 40f, opacity = 1f, red = shade, green = 0.3f, blue = 1 - shade, historyEntry = index.toLong()),
                    )
                    val offset = (index % 8) * 60f
                    val midStroke = index % 2 == 0
                    stroke(engine, 80f + offset, 80f, 900f - offset, 700f, if (midStroke) SAMPLES / 2 else SAMPLES)
                    if (midStroke) {
                        Thread.sleep((index % 5) * 6L)
                        hide(activity)
                        stroke(engine, 900f - offset, 700f, 80f, 80f + offset, SAMPLES / 2)
                        engine.endStroke()
                    } else {
                        engine.endStroke()
                        Thread.sleep((index % 5) * 6L)
                        hide(activity)
                    }
                    Thread.sleep(HIDDEN_MILLISECONDS)
                    instrumentation.runOnMainSync { activity.surfaceView.visibility = View.VISIBLE }
                    assertTrue("round $index: the window did not come back", attached.tryAcquire(10, TimeUnit.SECONDS))
                    Thread.sleep(VISIBLE_MILLISECONDS)
                }
                val history = settledHistory(engine)
                Log.i(TAG, "history $history")
                assertEquals("every stroke has an entry", ROUNDS.toLong(), history.entries)
            } finally {
                activity.onSurfaceDestroyed = null
                activity.onSurfaceChanged = null
                instrumentation.runOnMainSync { engine.detachSurface() }
                instrumentation.runOnMainSync { engine.close() }
            }
        } finally {
            activity.finish()
            scratch.deleteRecursively()
        }
    }

    private fun hide(activity: ProbeSurfaceActivity) = instrumentation.runOnMainSync { activity.surfaceView.visibility = View.GONE }

    private fun stroke(
        engine: Engine,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        count: Int,
    ) {
        val samples = StrokeSampleBuffer()
        for (index in 0 until count) {
            val t = index / (count - 1f)
            samples.add(
                x = x0 + (x1 - x0) * t,
                y = y0 + (y1 - y0) * t,
                pressure = 1f,
                eventTimeNanos = System.nanoTime(),
                toolType = MotionEvent.TOOL_TYPE_STYLUS,
            )
            if (index % 4 == 3) {
                engine.addStrokeSamples(samples)
                samples.clear()
                Thread.sleep(8)
            }
        }
        engine.addStrokeSamples(samples)
    }

    private fun stats(engine: Engine): EngineStats {
        val done = CountDownLatch(1)
        var result: EngineStats? = null
        engine.requestStats {
            result = it
            done.countDown()
        }
        check(done.await(30, TimeUnit.SECONDS)) { "stats timed out" }
        return checkNotNull(result)
    }

    private fun settledHistory(engine: Engine): HistoryStats {
        var history = checkNotNull(stats(engine).history)
        repeat(60) {
            if (history.capturesInFlight == 0L && history.entries == ROUNDS.toLong()) return history
            Thread.sleep(250)
            history = checkNotNull(stats(engine).history)
        }
        return history
    }

    private companion object {
        const val TAG = "FrontBufferDetach"
        const val CANVAS = 1200
        const val ROUNDS = 40
        const val SAMPLES = 64
        const val SETTLE_MILLISECONDS = 1500L
        const val HIDDEN_MILLISECONDS = 150L
        const val VISIBLE_MILLISECONDS = 250L
    }
}
