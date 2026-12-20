package com.gstube.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gstube.tv.ui.theme.TvColors

private val SUPPORTED_NEWS_COUNTRIES = listOf(
    "" to "Auto-detect",
    "India" to "India",
    "United States" to "United States",
    "United Kingdom" to "United Kingdom",
    "Canada" to "Canada",
    "Australia" to "Australia",
    "United Arab Emirates" to "UAE",
    "Singapore" to "Singapore",
    "Bangladesh" to "Bangladesh",
    "Nepal" to "Nepal"
)

private val INDIA_STATES = listOf(
    "" to "Auto-detect (IP)",
    "Assam" to "Assam",
    "Arunachal Pradesh" to "Arunachal Pradesh",
    "Meghalaya" to "Meghalaya",
    "Manipur" to "Manipur",
    "Mizoram" to "Mizoram",
    "Nagaland" to "Nagaland",
    "Tripura" to "Tripura",
    "Sikkim" to "Sikkim",
    "West Bengal" to "West Bengal",
    "Delhi" to "Delhi / NCR",
    "Maharashtra" to "Maharashtra",
    "Karnataka" to "Karnataka",
    "Tamil Nadu" to "Tamil Nadu",
    "Telangana" to "Telangana",
    "Andhra Pradesh" to "Andhra Pradesh",
    "Kerala" to "Kerala",
    "Gujarat" to "Gujarat",
    "Rajasthan" to "Rajasthan",
    "Uttar Pradesh" to "Uttar Pradesh",
    "Bihar" to "Bihar",
    "Jharkhand" to "Jharkhand",
    "Odisha" to "Odisha",
    "Madhya Pradesh" to "Madhya Pradesh",
    "Punjab" to "Punjab",
    "Haryana" to "Haryana",
    "Chhattisgarh" to "Chhattisgarh",
    "Uttarakhand" to "Uttarakhand",
    "Himachal Pradesh" to "Himachal Pradesh",
    "Jammu and Kashmir" to "Jammu & Kashmir",
    "Goa" to "Goa"
)

private fun statesForCountry(country: String): List<Pair<String, String>> = when (country) {
    "", "India" -> INDIA_STATES
    "United States" -> listOf("" to "National Only", "California" to "California", "New York" to "New York", "Texas" to "Texas", "Florida" to "Florida", "Washington" to "Washington", "Illinois" to "Illinois")
    "United Kingdom" -> listOf("" to "National Only", "London" to "London", "England" to "England", "Scotland" to "Scotland", "Wales" to "Wales")
    "Canada" -> listOf("" to "National Only", "Ontario" to "Ontario", "British Columbia" to "British Columbia", "Quebec" to "Quebec", "Alberta" to "Alberta")
    "Australia" -> listOf("" to "National Only", "New South Wales" to "New South Wales", "Victoria" to "Victoria", "Queensland" to "Queensland", "Western Australia" to "Western Australia")
    else -> listOf("" to "National / All Regions")
}

@Composable
fun TvNewsLocationDialog(
    currentCountry: String,
    currentState: String,
    onDismiss: () -> Unit,
    onApply: (country: String, state: String) -> Unit
) {
    var chosenCountry by remember { mutableStateOf(currentCountry) }
    var chosenState by remember { mutableStateOf(currentState) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    val stateList = remember(chosenCountry) { statesForCountry(chosenCountry) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF18191E),
        titleContentColor = Color.White,
        textContentColor = TvColors.TextSecondary,
        title = {
            Column {
                Text("News Country & State", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    "Set your exact State & Country for local + national news channels",
                    fontSize = 12.sp,
                    color = TvColors.TextSecondary
                )
            }
        },
        text = {
            Column(modifier = Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Country:", color = TvColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 12.dp)
                ) {
                    items(SUPPORTED_NEWS_COUNTRIES, key = { "c_${it.first}" }) { (value, label) ->
                        var focused by remember { mutableStateOf(false) }
                        val selected = chosenCountry == value
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (focused) TvColors.FocusFill else if (selected) TvColors.Red else Color(0xFF282830))
                                .tvClickable(onFocusChange = { focused = it }) {
                                    chosenCountry = value
                                    val valid = statesForCountry(value).any { it.first == chosenState }
                                    if (!valid) chosenState = ""
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, color = if (focused) TvColors.FocusText else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Text("State / Region (tap a state to apply immediately):", color = TvColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(210.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(stateList.withIndex().toList(), key = { "s_${it.value.first}_${it.index}" }) { (idx, entry) ->
                        val (value, label) = entry
                        var focused by remember { mutableStateOf(false) }
                        val selected = chosenState.equals(value, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (idx == 1) Modifier.focusRequester(firstFocus) else Modifier)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) TvColors.FocusFill else Color(0xFF22232A))
                                .border(1.dp, if (selected && !focused) TvColors.Red else Color.Transparent, RoundedCornerShape(10.dp))
                                .tvClickable(onFocusChange = { focused = it }) {
                                    val resolvedCountry = if (value.isNotBlank() && chosenCountry.isBlank() && INDIA_STATES.any { it.first == value }) {
                                        "India"
                                    } else chosenCountry
                                    onApply(resolvedCountry, value)
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = if (focused) TvColors.FocusText else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            if (selected) {
                                Text("✓ Selected", color = if (focused) TvColors.Red else Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            var applyFoc by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (applyFoc) TvColors.FocusFill else TvColors.Red)
                    .tvClickable(onFocusChange = { applyFoc = it }) {
                        onApply(chosenCountry, chosenState)
                    }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text("Save & Refresh News", color = if (applyFoc) TvColors.FocusText else Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            var cancelFoc by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (cancelFoc) TvColors.FocusFill else Color(0xFF2C2D34))
                    .tvClickable(onFocusChange = { cancelFoc = it }) { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text("Cancel", color = if (cancelFoc) TvColors.FocusText else Color.White)
            }
        }
    )
}
