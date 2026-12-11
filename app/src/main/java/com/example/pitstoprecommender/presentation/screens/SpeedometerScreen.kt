package com.example.pitstoprecommender.presentation.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.presentation.components.DimButton
import com.example.pitstoprecommender.presentation.components.DimIconButton
import com.example.pitstoprecommender.presentation.theme.PitstopColor
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.offset

private const val GRAVITY = 9.80665f
private const val MAX_SPEED_KMH = 180f
private const val MAX_G_AXIS = 1.5f

// Gauge geometry: the arc covers 240°, leaving a 120° gap at the bottom.
private const val ARC_START_DEG = 150f
private const val ARC_SWEEP_DEG = 240f

/**
 * Speedometer: one page, no scrolling.
 * Portrait: three indicators stacked. Landscape: three side by side.
 * All three share the same size, computed from the space left after their captions.
 * Sensors: GPS (speed), linear accelerometer (G-force), gyroscope (turn rate),
 * magnetometer + raw accelerometer (compass heading).
 */
@SuppressLint("MissingPermission")
@Composable
fun SpeedometerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var hasLocation by remember { mutableStateOf(hasLocationPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasLocation = result.values.any { it }
    }

    var speedKmh by remember { mutableFloatStateOf(0f) }
    var gpsStatus by remember { mutableStateOf("") }
    var gx by remember { mutableFloatStateOf(0f) }
    var gy by remember { mutableFloatStateOf(0f) }
    var sensorStatus by remember { mutableStateOf("") }
    var turnRate by remember { mutableFloatStateOf(0f) }
    var gyroStatus by remember { mutableStateOf("") }
    var heading by remember { mutableFloatStateOf(0f) }
    var compassStatus by remember { mutableStateOf("") }

    DisposableEffect(hasLocation) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val linear = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val raw = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val mag = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val useLinear = linear != null

        sensorStatus = when {
            raw == null && linear == null -> "No accelerometer on this device"
            !useLinear -> "Using accelerometer (linear sensor missing)"
            else -> ""
        }
        gyroStatus = if (gyro == null) "Gyroscope not available" else ""
        compassStatus = when {
            mag == null -> "Magnetometer not available"
            raw == null -> "Accelerometer needed for compass"
            else -> ""
        }

        val gravityLowPass = FloatArray(3)
        val lastAccel = FloatArray(3)
        val lastMag = FloatArray(3)
        val rotation = FloatArray(9)
        val orientation = FloatArray(3)
        var hasAccel = false
        var hasMag = false

        // Heading = direction the device's top edge points, from gravity + magnetic field.
        fun updateHeading() {
            if (!hasAccel || !hasMag) return
            if (!SensorManager.getRotationMatrix(rotation, null, lastAccel, lastMag)) return
            SensorManager.getOrientation(rotation, orientation)
            heading = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
        }

        val sensorListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val v = event.values
                when (event.sensor.type) {
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        gx = v[0] / GRAVITY
                        gy = v[1] / GRAVITY
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        v.copyInto(lastAccel)
                        hasAccel = true
                        // Fallback for G-force when the linear sensor is missing: remove gravity with a low-pass estimate.
                        if (!useLinear) {
                            for (i in 0..2) gravityLowPass[i] = 0.9f * gravityLowPass[i] + 0.1f * v[i]
                            gx = (v[0] - gravityLowPass[0]) / GRAVITY
                            gy = (v[1] - gravityLowPass[1]) / GRAVITY
                        }
                        updateHeading()
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        v.copyInto(lastMag)
                        hasMag = true
                        updateHeading()
                    }
                    Sensor.TYPE_GYROSCOPE -> {
                        // Rotation around the device Z axis (rad/s), converted to degrees per second.
                        turnRate = Math.toDegrees(v[2].toDouble()).toFloat()
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        linear?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME) }
        raw?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME) }
        gyro?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME) }
        mag?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }

        // ---- GPS: speed from the fix, or from distance between two fixes if the fix has no speed.
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var lastFix: Location? = null
        val locationListener = LocationListener { loc ->
            val prev = lastFix
            speedKmh = when {
                loc.hasSpeed() -> loc.speed * 3.6f
                prev != null && loc.time > prev.time ->
                    prev.distanceTo(loc) / ((loc.time - prev.time) / 1000f) * 3.6f
                else -> speedKmh
            }
            lastFix = loc
            gpsStatus = "GPS fix · ±${max(loc.accuracy, 1f).roundToInt()} m"
        }

        if (!hasLocation) {
            gpsStatus = "Allow location to show speed"
        } else if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            gpsStatus = "GPS is off. Turn on location."
        } else {
            gpsStatus = "Waiting for GPS fix…"
            try {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, locationListener)
            } catch (e: SecurityException) {
                gpsStatus = "Location permission missing"
            }
        }

        onDispose {
            sensorManager.unregisterListener(sensorListener)
            locationManager.removeUpdates(locationListener)
        }
    }

    // Portrait: back button bottom-left. Landscape: back button bottom-right, so the content keeps clear of it.
    val contentPadding = if (isLandscape) {
        PaddingValues(start = 24.dp, end = 96.dp, top = 12.dp, bottom = 12.dp)
    } else {
        PaddingValues(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 88.dp)
    }

    Box(Modifier.fillMaxSize().background(PitstopColor.Background)) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
            if (isLandscape) {
                // Three indicators side by side. Size is limited by width and by height minus captions.
                val visual = minOf(maxWidth / 3.6f, maxHeight - 150.dp)
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SpeedBlock(speedKmh, visual, gpsStatus)
                    GForceBlock(gx, gy, visual, sensorStatus)
                    CompassBlock(heading, turnRate, visual, compassStatus, gyroStatus)
                }
            } else {
                // Three indicators stacked. Size is limited by width and by height minus the captions.
                val visual = minOf(maxWidth * 0.55f, (maxHeight - 260.dp) / 3f)
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    SpeedBlock(speedKmh, visual, gpsStatus)
                    GForceBlock(gx, gy, visual, sensorStatus)
                    CompassBlock(heading, turnRate, visual, compassStatus, gyroStatus)
                }
            }
        }

        DimIconButton(
            onClick = onBack,
            modifier = Modifier
                .align(if (isLandscape) androidx.compose.ui.Alignment.BottomEnd else androidx.compose.ui.Alignment.BottomStart)
                .padding(
                    start = if (isLandscape) 0.dp else 16.dp,
                    end = if (isLandscape) 16.dp else 0.dp,
                    bottom = 16.dp,
                )
                .size(56.dp),
        ) {
            BackImage()
        }

        if (!hasLocation) {
            DimButton(
                onClick = {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    )
                },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            ) {
                Text("Allow location")
            }
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

@Composable
private fun BackImage() {
    Image(
        painter = painterResource(R.drawable.ic_back),
        contentDescription = "Back",
        modifier = Modifier.size(48.dp),
    )
}

@Composable
private fun BlockTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
}

@Composable
private fun StatusLine(text: String) {
    if (text.isEmpty()) return
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = PitstopColor.Navy.copy(alpha = 0.8f),
        maxLines = 1,
    )
}

@Composable
private fun SpeedBlock(speedKmh: Float, visual: Dp, status: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BlockTitle("Speed")
        Spacer(Modifier.height(6.dp))
        SpeedGauge(speedKmh, visual)
        StatusLine(status)
    }
}

@Composable
private fun GForceBlock(gx: Float, gy: Float, visual: Dp, status: String) {
    val totalG = sqrt(gx * gx + gy * gy)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BlockTitle("G-Force")
        Spacer(Modifier.height(6.dp))
        GForceBox(gx, gy, visual)
        Spacer(Modifier.height(6.dp))
        Text(
            String.format(Locale.US, "%.2fG", totalG),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
        )
        StatusLine(status)
    }
}

@Composable
private fun CompassBlock(heading: Float, turnRate: Float, visual: Dp, compassStatus: String, gyroStatus: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BlockTitle("Compass & Turn")
        Spacer(Modifier.height(6.dp))
        CompassDial(heading, visual)
        Spacer(Modifier.height(6.dp))
        Text(
            "${cardinal(heading)} · ${heading.roundToInt()}°",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
        )
        Text(
            String.format(Locale.US, "Belok %.1f °/s", turnRate),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = PitstopColor.Navy,
        )
        StatusLine(compassStatus)
        StatusLine(gyroStatus)
    }
}

/** Rose rotates opposite to the heading so "N" always points to north. The blue marker at the top is the device's facing. */
@Composable
private fun CompassDial(heading: Float, dialSize: Dp) {
    Box(Modifier.size(dialSize), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().rotate(-heading)) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f - 6.dp.toPx()
                drawCircle(
                    color = PitstopColor.Navy.copy(alpha = 0.3f),
                    radius = r,
                    center = c,
                    style = Stroke(2.dp.toPx()),
                )
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    val dx = sin(a).toFloat()
                    val dy = -cos(a).toFloat()
                    val inner = if (i % 3 == 0) r - size.minDimension * 0.08f else r - size.minDimension * 0.04f
                    drawLine(
                        color = PitstopColor.Navy.copy(alpha = 0.5f),
                        start = Offset(c.x + dx * inner, c.y + dy * inner),
                        end = Offset(c.x + dx * r, c.y + dy * r),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
            Text(
                "N",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = PitstopColor.Blue,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = dialSize * 0.12f),
            )
        }
        // Fixed marker at the top of the dial: the direction the device is facing.
        Canvas(Modifier.fillMaxSize()) {
            val p = Path().apply {
                moveTo(size.width / 2f, 0f)
                lineTo(size.width / 2f - size.width * 0.04f, size.height * 0.07f)
                lineTo(size.width / 2f + size.width * 0.04f, size.height * 0.07f)
                close()
            }
            drawPath(p, PitstopColor.Blue)
        }
    }
}

private fun cardinal(deg: Float): String {
    val names = listOf("U", "TL", "T", "TG", "S", "BD", "B", "BL")
    val idx = (((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
    return names[idx]
}

@Composable
private fun SpeedGauge(speedKmh: Float, gaugeSize: Dp) {
    val fraction = (speedKmh / MAX_SPEED_KMH).coerceIn(0f, 1f)
    // The arc's circle is centred horizontally and its centre is at half the gauge width from the top.
    // The layout only reserves 82% of that width in height, because the bottom quarter of the circle is empty.
    Box(Modifier.size(width = gaugeSize, height = gaugeSize * 0.82f)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.width * 0.12f
            val inset = stroke / 2f
            val diameter = size.width - stroke
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset(inset, inset)

            // Track: the full 240° arc in dark grey.
            drawArc(
                color = Color(0xFF4A4A4A),
                startAngle = ARC_START_DEG,
                sweepAngle = ARC_SWEEP_DEG,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )

            // Progress: deep blue at the bottom-left, sky toward the top.
            if (fraction > 0f) {
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(PitstopColor.Blue, PitstopColor.Sky),
                        start = Offset(0f, size.height),
                        end = Offset(0f, 0f),
                    ),
                    startAngle = ARC_START_DEG,
                    sweepAngle = ARC_SWEEP_DEG * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        // The text is shifted down so its centre matches the arc's centre (0.5 × width),
        // not the centre of the shorter box (0.41 × width).
        Column(
            Modifier
                .fillMaxSize()
                .offset(y = gaugeSize * 0.09f),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "${speedKmh.roundToInt()}",
                fontSize = (gaugeSize.value * 0.31f).sp,
                fontWeight = FontWeight.Bold,
                color = PitstopColor.Navy,
            )
            Text(
                "km/h",
                fontSize = (gaugeSize.value * 0.11f).coerceAtLeast(12f).sp,
                fontWeight = FontWeight.Bold,
                color = PitstopColor.Navy,
            )
        }
    }
}

@Composable
private fun GForceBox(gx: Float, gy: Float, boxSize: Dp) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .size(boxSize)
            .clip(shape)
            .background(Color.White)
            .border(2.dp, Color.Black.copy(alpha = 0.5f), shape),
    ) {
        Canvas(Modifier.size(boxSize)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = size.width / 2f - size.width * 0.08f   // edge of the scale = MAX_G_AXIS
            val gridColor = PitstopColor.Navy.copy(alpha = 0.18f)
            val axisColor = PitstopColor.Navy.copy(alpha = 0.35f)
            val thin = 1.dp.toPx()

            // Rings at 0.5G, 1.0G and 1.5G.
            listOf(0.5f, 1.0f, 1.5f).forEach { g ->
                drawCircle(
                    color = gridColor,
                    radius = radius * g / MAX_G_AXIS,
                    center = Offset(cx, cy),
                    style = Stroke(thin),
                )
            }

            // Crosshair axes.
            drawLine(axisColor, Offset(cx - radius, cy), Offset(cx + radius, cy), strokeWidth = thin)
            drawLine(axisColor, Offset(cx, cy - radius), Offset(cx, cy + radius), strokeWidth = thin)

            // Tick marks every 0.25G on both axes.
            val tick = size.width * 0.03f
            var g = 0.25f
            while (g <= MAX_G_AXIS + 0.001f) {
                val d = radius * g / MAX_G_AXIS
                drawLine(axisColor, Offset(cx + d, cy - tick), Offset(cx + d, cy + tick), strokeWidth = thin)
                drawLine(axisColor, Offset(cx - d, cy - tick), Offset(cx - d, cy + tick), strokeWidth = thin)
                drawLine(axisColor, Offset(cx - tick, cy + d), Offset(cx + tick, cy + d), strokeWidth = thin)
                drawLine(axisColor, Offset(cx - tick, cy - d), Offset(cx + tick, cy - d), strokeWidth = thin)
                g += 0.25f
            }

            // Dot: blue with a white ring so it stays visible on the grid.
            val px = cx + (gx / MAX_G_AXIS).coerceIn(-1f, 1f) * radius
            val py = cy - (gy / MAX_G_AXIS).coerceIn(-1f, 1f) * radius
            val dotRadius = size.width * 0.04f
            drawCircle(color = Color.White, radius = dotRadius + 2.dp.toPx(), center = Offset(px, py))
            drawCircle(color = PitstopColor.Blue, radius = dotRadius, center = Offset(px, py))
        }
    }
}