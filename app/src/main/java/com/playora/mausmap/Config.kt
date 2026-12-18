package com.playora.mausmap

import org.json.JSONArray
import org.json.JSONObject

/** Linux evdev codes used by the mapper. */
object Codes {
    const val KEY_GRAVE = 41   // ` / ~ key: turns mapping on/off
    const val KEY_W = 17
    const val KEY_A = 30
    const val KEY_S = 31
    const val KEY_D = 32
    const val BTN_LEFT = 272
    const val BTN_RIGHT = 273
}

/** One keyboard key or mouse button pinned to a spot on screen. x/y are 0..1 of the landscape screen. */
class KeyPoint(val code: Int, val label: String, var x: Float, var y: Float)

class Config {
    val keys = mutableListOf<KeyPoint>()

    // Movement joystick (W A S D)
    var joyX = 0.17f
    var joyY = 0.70f
    var joyR = 0.11f          // radius, as a fraction of screen height
    var joyUp = Codes.KEY_W
    var joyLeft = Codes.KEY_A
    var joyDown = Codes.KEY_S
    var joyRight = Codes.KEY_D

    // Camera (mouse look)
    var lookX = 0.62f
    var lookY = 0.42f
    var lookR = 0.22f
    var sens = 1.2f

    var toggle = Codes.KEY_GRAVE

    // Real landscape screen size in pixels, filled in before sending to the service
    var w = 0f
    var h = 0f

    fun toJson(): String {
        val o = JSONObject()
        val arr = JSONArray()
        for (k in keys) {
            arr.put(JSONObject().put("code", k.code).put("label", k.label)
                .put("x", k.x.toDouble()).put("y", k.y.toDouble()))
        }
        o.put("keys", arr)
        o.put("joyX", joyX.toDouble()).put("joyY", joyY.toDouble()).put("joyR", joyR.toDouble())
        o.put("joyUp", joyUp).put("joyLeft", joyLeft).put("joyDown", joyDown).put("joyRight", joyRight)
        o.put("lookX", lookX.toDouble()).put("lookY", lookY.toDouble()).put("lookR", lookR.toDouble())
        o.put("sens", sens.toDouble()).put("toggle", toggle)
        o.put("w", w.toDouble()).put("h", h.toDouble())
        return o.toString()
    }

    companion object {
        fun default(): Config {
            val c = Config()
            c.keys.add(KeyPoint(Codes.BTN_LEFT, "Klik M", 0.86f, 0.62f))
            c.keys.add(KeyPoint(Codes.BTN_RIGHT, "Klik D", 0.93f, 0.40f))
            return c
        }

        fun parse(json: String?): Config {
            if (json.isNullOrEmpty()) return default()
            return try {
                val o = JSONObject(json)
                val c = Config()
                val arr = o.optJSONArray("keys") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val k = arr.getJSONObject(i)
                    c.keys.add(KeyPoint(k.getInt("code"), k.optString("label", "?"),
                        k.getDouble("x").toFloat(), k.getDouble("y").toFloat()))
                }
                c.joyX = o.optDouble("joyX", c.joyX.toDouble()).toFloat()
                c.joyY = o.optDouble("joyY", c.joyY.toDouble()).toFloat()
                c.joyR = o.optDouble("joyR", c.joyR.toDouble()).toFloat()
                c.joyUp = o.optInt("joyUp", c.joyUp)
                c.joyLeft = o.optInt("joyLeft", c.joyLeft)
                c.joyDown = o.optInt("joyDown", c.joyDown)
                c.joyRight = o.optInt("joyRight", c.joyRight)
                c.lookX = o.optDouble("lookX", c.lookX.toDouble()).toFloat()
                c.lookY = o.optDouble("lookY", c.lookY.toDouble()).toFloat()
                c.lookR = o.optDouble("lookR", c.lookR.toDouble()).toFloat()
                c.sens = o.optDouble("sens", c.sens.toDouble()).toFloat()
                c.toggle = o.optInt("toggle", c.toggle)
                c.w = o.optDouble("w", 0.0).toFloat()
                c.h = o.optDouble("h", 0.0).toFloat()
                c
            } catch (t: Throwable) {
                default()
            }
        }
    }
}
