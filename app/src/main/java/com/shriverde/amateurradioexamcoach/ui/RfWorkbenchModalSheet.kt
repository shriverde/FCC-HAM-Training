package com.shriverde.amateurradioexamcoach.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shriverde.amateurradioexamcoach.data.LicenseElement
import com.shriverde.amateurradioexamcoach.data.usAmateurBandPlan
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

private val tabs = listOf("Ohm’s Law", "RF & dB", "US Band Plan", "Flash Drills")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RfWorkbenchModalSheet(onDismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxHeight(0.86f).imePadding()) {
            Text("RF Workbench", modifier = Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp) {
                tabs.forEachIndexed { index, label ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
                }
            }
            stateHolder.SaveableStateProvider(tab) {
                Column(
                    Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (tab) {
                        0 -> OhmsLawSolver()
                        1 -> RfCalculator()
                        2 -> BandPlan()
                        3 -> FlashDrills()
                    }
                }
            }
        }
    }
}

private enum class Quantity(val label: String, val unit: String) {
    VOLTAGE("Voltage (E)", "V"),
    CURRENT("Current (I)", "A"),
    RESISTANCE("Resistance (R)", "Ω"),
    POWER("Power (P)", "W"),
}

@Composable
private fun OhmsLawSolver() {
    var entries by rememberSaveable { mutableStateOf(ArrayList(List(Quantity.entries.size) { "" })) }
    val entered = entries.count { it.isNotBlank() }
    val values = Quantity.entries.mapNotNull { quantity ->
        positiveNumber(entries[quantity.ordinal], allowZero = true)?.let { quantity to it }
    }.toMap()
    Text("Enter any two values for a resistive circuit.")
    Quantity.entries.forEach { quantity ->
        val entry = entries[quantity.ordinal]
        NumberField(
            value = entry,
            label = "${quantity.label} · ${quantity.unit}",
            onChange = { entries = ArrayList(entries).apply { set(quantity.ordinal, it) } },
            enabled = entered < 2 || entry.isNotBlank(),
            isError = entry.isNotBlank() && quantity !in values,
        )
    }
    if (entered > 0) {
        OutlinedButton(onClick = { entries = ArrayList(List(Quantity.entries.size) { "" }) }) { Text("Clear inputs") }
    }
    if (values.size == 2) {
        val solved = solveOhmsLaw(values)
        if (solved == null) {
            Text("These inputs do not give a unique finite solution.", color = MaterialTheme.colorScheme.error)
        } else {
            solved.filterKeys { it !in values }.forEach { (quantity, result) ->
                Text("${quantity.label} = ${formatValue(result)} ${quantity.unit}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private fun solveOhmsLaw(values: Map<Quantity, Double>): Map<Quantity, Double>? {
    val e = values[Quantity.VOLTAGE]
    val i = values[Quantity.CURRENT]
    val r = values[Quantity.RESISTANCE]
    val p = values[Quantity.POWER]
    val (voltage, current) = when {
        e != null && i != null -> e to i
        e != null && r != null -> e to e / r
        e != null && p != null -> e to p / e
        i != null && r != null -> i * r to i
        i != null && p != null -> p / i to i
        r != null && p != null -> sqrt(p) * sqrt(r) to sqrt(p) / sqrt(r)
        else -> return null
    }
    val resistance = r ?: voltage / current
    val power = p ?: voltage * current
    val result = listOf(voltage, current, resistance, power)
    return if (result.all { it.isFinite() }) Quantity.entries.zip(result).toMap() else null
}

@Composable
private fun RfCalculator() {
    var frequency by rememberSaveable { mutableStateOf("") }
    var decibels by rememberSaveable { mutableStateOf("") }
    val mhz = positiveNumber(frequency)
    val db = readNumber(decibels)
    Text("Wavelength and quarter-wave vertical", style = MaterialTheme.typography.titleMedium)
    NumberField(frequency, "Frequency (MHz)", { frequency = it }, isError = frequency.isNotBlank() && mhz == null)
    if (mhz != null) {
        val wavelength = 300 / mhz
        if (wavelength.isFinite()) {
            Text("Wavelength (300 ÷ MHz): ${formatValue(wavelength)} m")
            Text("Free-space quarter wave: ${formatValue(wavelength / 4)} m (${formatValue(wavelength / 4 / 0.3048)} ft)")
            Text("Typical wire starting length (234 ÷ MHz): ${formatValue(234 / mhz)} ft")
        } else {
            Text("Frequency is too small to calculate.", color = MaterialTheme.colorScheme.error)
        }
    }

    Text("Decibel ratios", style = MaterialTheme.typography.titleMedium)
    NumberField(
        decibels, "Gain or loss (dB)", { decibels = it },
        isError = decibels.isNotBlank() && db == null,
        allowNegative = true,
    )
    db?.let {
        val power = 10.0.pow(it / 10)
        val voltage = 10.0.pow(it / 20)
        if (power.isFinite() && power > 0 && voltage.isFinite()) {
            Text("Power ratio: ${formatValue(power)} : 1")
            Text("Voltage ratio at equal impedance: ${formatValue(voltage)} : 1")
        } else {
            Text("This ratio is outside the calculator’s range.", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun BandPlan() {
    var element by rememberSaveable { mutableStateOf(LicenseElement.TECHNICIAN) }
    val privileges = remember(element) { usAmateurBandPlan(element) }
    LicenseFilters(element) { element = it }
    Text("U.S. ITU Region 2 · FCC Part 97")
    Text("Use the minimum necessary transmitter power. Spread spectrum has a 10 W PEP limit. See §§ 97.301–97.313 for geographic, sharing, and emission rules.")
    privileges.forEach { row ->
        Card {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${row.band} · ${row.frequencies}", style = MaterialTheme.typography.titleMedium)
                Text(row.modes)
                Text(row.power)
                row.details?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

private val qCodes = listOf(
    "QRM" to "Interference from other stations or man-made sources.",
    "QRN" to "Atmospheric noise or static.",
    "QSY" to "Change transmitting frequency.",
    "QTH" to "Station location.",
    "QSL" to "Acknowledge receipt.",
    "QRP" to "Reduce transmitter power. Also used for low-power operation.",
)
private val phoneticAlphabet = ('A'..'Z').map(Char::toString).zip(
    listOf(
        "Alfa", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel", "India", "Juliett",
        "Kilo", "Lima", "Mike", "November", "Oscar", "Papa", "Quebec", "Romeo", "Sierra", "Tango",
        "Uniform", "Victor", "Whiskey", "X-ray", "Yankee", "Zulu",
    ),
)

@Composable
private fun FlashDrills() {
    var isPhonetics by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable(isPhonetics) { mutableIntStateOf(0) }
    var revealed by rememberSaveable(isPhonetics, index) { mutableStateOf(false) }
    val cards = if (isPhonetics) phoneticAlphabet else qCodes
    val (prompt, answer) = cards[index % cards.size]
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !isPhonetics, onClick = { isPhonetics = false }, label = { Text("Q-codes") })
        FilterChip(selected = isPhonetics, onClick = { isPhonetics = true }, label = { Text("ITU phonetics") })
    }
    Text("Card ${index + 1} of ${cards.size}", style = MaterialTheme.typography.labelLarge)
    Card(onClick = { revealed = !revealed }) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(prompt, style = MaterialTheme.typography.headlineMedium)
            Text(if (revealed) answer else "Tap to reveal")
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            revealed = false
            index = (index + cards.lastIndex) % cards.size
        }) { Text("Previous") }
        Button(onClick = {
            revealed = false
            index = (index + 1) % cards.size
        }) { Text("Next card") }
    }
}

@Composable
private fun NumberField(
    value: String,
    label: String,
    onChange: (String) -> Unit,
    enabled: Boolean = true,
    isError: Boolean = false,
    allowNegative: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (allowNegative) KeyboardType.Text else KeyboardType.Decimal),
    )
}

private fun readNumber(input: String): Double? = input.trim().replace(',', '.').replace('−', '-')
    .toDoubleOrNull()?.takeIf { it.isFinite() }

private fun positiveNumber(input: String, allowZero: Boolean = false): Double? =
    readNumber(input)?.takeIf { it > 0 || (allowZero && it == 0.0) }

private fun formatValue(value: Double): String = String.format(Locale.getDefault(), "%.5g", value)
