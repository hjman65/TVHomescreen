package com.tvhomescreen.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.common.FadingBackground
import com.tvhomescreen.ui.common.entrance
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvhomescreen.LauncherViewModel
import com.tvhomescreen.data.AmbientConfig
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.LayoutStyle
import com.tvhomescreen.data.MaxProfiles
import com.tvhomescreen.data.Profile
import com.tvhomescreen.data.SetupLook
import com.tvhomescreen.data.TempUnit
import com.tvhomescreen.data.Wallpaper
import com.tvhomescreen.ui.common.HintText
import com.tvhomescreen.ui.common.MenuRow
import com.tvhomescreen.ui.common.SectionLabel
import com.tvhomescreen.ui.common.Trailing
import com.tvhomescreen.ui.common.promptText
import com.tvhomescreen.ui.home.ProfileAvatar
import com.tvhomescreen.ui.home.ProfileColorPicker
import com.tvhomescreen.ui.home.ProfileIconPicker
import com.tvhomescreen.ui.home.avatar
import com.tvhomescreen.ui.home.profileColor
import com.tvhomescreen.ui.settings.AccentPicker
import com.tvhomescreen.ui.theme.LauncherTheme
import com.tvhomescreen.ui.theme.Surface1
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary
import com.tvhomescreen.ui.theme.brush
import com.tvhomescreen.ui.theme.color
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step(val title: String, val blurb: String) {
    WELCOME("Welcome", "Let's get this TV ready. It takes about a minute, and you can change everything later in Settings."),
    PEOPLE("Who uses this TV?", "Add a profile for each person. Everyone gets their own look, favorite apps, Jellyfin account and settings."),
    ADMIN("Who's in charge?", "The admin adds and removes profiles, and manages what everyone shares: Home Assistant, the weather location and updates."),
    LOOK("Pick a look", "Everyone starts with this. Each person can change their own look later."),
    PREFS("A few settings", "Where you are for the weather, and how the TV behaves when nobody's using it."),
    DONE("All set", "You can change any of this in Settings."),
}

/**
 * First-launch setup, also offered again from the admin settings. Nothing is saved until the
 * last step, except the weather location, which is looked up as soon as it's entered.
 */
@Composable
fun SetupScreen(vm: LauncherViewModel, settings: LauncherSettings, onSignInJellyfin: () -> Unit) {
    var people by remember { mutableStateOf(settings.profiles.map { it.copy(data = settings.dataOf(it)) }) }
    var adminId by remember { mutableStateOf(settings.adminProfile?.id ?: people.firstOrNull()?.id.orEmpty()) }
    var pin by remember { mutableStateOf(settings.adminPin) }
    var askOnWake by remember { mutableStateOf(settings.askProfileOnWake) }
    var look by remember {
        mutableStateOf(SetupLook(settings.layout, settings.wallpaper, settings.accent, settings.weather.unit, settings.showClock, settings.ambient.idleMinutes))
    }
    var step by remember { mutableStateOf(Step.WELCOME) }
    var editing by remember { mutableStateOf<String?>(null) }

    fun finish(jellyfin: Boolean) {
        vm.finishSetup(people, adminId, pin, look, askOnWake)
        if (jellyfin) onSignInJellyfin()
    }

    BackHandler {
        when {
            editing != null -> editing = null
            step != Step.WELCOME -> step = Step.entries[step.ordinal - 1]
        }
    }

    LauncherTheme(look.accent) {
        // Deeper (the next step, or into a profile) comes in from the right; Back from the left.
        fun AnimatedContentTransitionScope<SetupView>.forward(): Boolean {
            val (fromStep, fromEdit) = initialState
            val (toStep, toEdit) = targetState
            return toStep.ordinal > fromStep.ordinal || (toStep == fromStep && toEdit != null && fromEdit == null)
        }
        // People already on screen never animate again; only someone just added pops in.
        val seen = remember { people.map { it.id }.toMutableSet() }
        // Each page keeps the people it was showing, so a page sliding away never changes under you.
        val view = SetupView(step, editing, people)

        Box(Modifier.fillMaxSize()) {
            FadingBackground(look.wallpaper.brush(), Modifier.fillMaxSize())
            Row(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
            ) {
                // Left: where you are and what this step is about, with a small preview of the result.
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .entrance(Motion.Short, rise = 0f, shiftX = -160f)
                        .padding(start = 80.dp, top = 80.dp, end = 48.dp, bottom = 64.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val accent = look.accent.color()
                        Step.entries.forEach { s ->
                            val w by animateDpAsState(if (s == step) 36.dp else 18.dp, Motion.soft(), label = "dot")
                            val c by animateColorAsState(
                                if (s.ordinal <= step.ordinal) accent else Color.White.copy(alpha = 0.2f), Motion.move(), label = "dotColor",
                            )
                            Box(Modifier.height(4.dp).width(w).clip(CircleShape).background(c))
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                    AnimatedContent(
                        view,
                        transitionSpec = { with(Motion) { glideTransform(forward()) }.using(SizeTransform(clip = false)) },
                        contentKey = { it.step to it.editing },
                        label = "setupTitle",
                    ) { (shownStep, shownEdit, shownPeople) ->
                        val edited = shownPeople.firstOrNull { it.id == shownEdit }
                        Column {
                            Text(
                                if (edited != null) edited.name.ifBlank { "New profile" } else shownStep.title,
                                style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                if (edited != null) "Choose a name, a color and a picture." else shownStep.blurb,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                                color = TextSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val edited = people.firstOrNull { it.id == editing }
                    val showcase = when {
                        edited != null -> "edit"
                        step == Step.PEOPLE || step == Step.ADMIN || step == Step.DONE -> "people"
                        step == Step.LOOK -> "look"
                        else -> "none"
                    }
                    AnimatedContent(
                        showcase,
                        transitionSpec = { with(Motion) { riseTransform() }.using(SizeTransform(clip = false)) },
                        contentAlignment = Alignment.BottomStart,
                        label = "setupShowcase",
                    ) { shown ->
                        when (shown) {
                            "edit" -> people.firstOrNull { it.id == editing }?.let {
                                ProfileAvatar(it.avatar(), 160.dp)
                            }
                            "people" -> Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                people.forEach { p ->
                                    key(p.id) {
                                        val fresh = remember { p.id !in seen }
                                        SideEffect { seen += p.id }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = if (fresh) Modifier.entrance(Motion.Short, rise = 0f, fromScale = 0.5f) else Modifier,
                                        ) {
                                            ProfileAvatar(p.avatar(), 88.dp)
                                            Spacer(Modifier.height(10.dp))
                                            Text(
                                                p.name + if (p.id == adminId && step != Step.PEOPLE) " · admin" else "",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                            "look" -> LookPreview(look, people.firstOrNull { it.id == adminId } ?: people.firstOrNull())
                            else -> Unit
                        }
                    }
                }
    
                // Right: the choices. The panel slides in once, then each step slides over the last.
                AnimatedContent(
                    view,
                    transitionSpec = { with(Motion) { pushTransform(forward()) } },
                    contentKey = { it.step to it.editing },
                    label = "setupChoices",
                    modifier = Modifier.width(500.dp).fillMaxHeight()
                        .entrance(rise = 0f, shiftX = 500f, fade = false)
                        .clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
                        .background(Surface1.copy(alpha = 0.94f))
                        .padding(horizontal = 16.dp),
                ) { (shownStep, shownEdit, shownPeople) ->
                    val first = remember { FocusRequester() }
                    val ed = shownPeople.firstOrNull { it.id == shownEdit }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 40.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (ed != null) {
                            item {
                                PersonEditor(
                                    person = ed,
                                    canRemove = true,
                                    first = first,
                                    onChange = { changed -> people = people.map { if (it.id == changed.id) changed else it } },
                                    onRemove = {
                                        people = people.filterNot { it.id == ed.id }
                                        if (adminId == ed.id) adminId = people.firstOrNull()?.id.orEmpty()
                                        editing = null
                                    },
                                    onDone = { editing = null },
                                )
                            }
                        } else when (shownStep) {
                            Step.WELCOME -> welcome(first, canSkip = settings.profiles.isNotEmpty(), onNext = { step = Step.PEOPLE }, onSkip = { vm.updateSettings { it.copy(setupDone = true) } })
                            Step.PEOPLE -> peopleStep(shownPeople, first,
                                onEdit = { editing = it },
                                onAdd = {
                                    val p = vm.newProfile(settings.copy(profiles = people), "")
                                    people = people + p.copy(name = "")
                                    if (adminId.isBlank()) adminId = p.id
                                    editing = p.id
                                },
                                onNext = { step = Step.ADMIN })
                            Step.ADMIN -> item {
                                AdminStep(shownPeople, adminId, pin, askOnWake, first,
                                    onAdmin = { adminId = it },
                                    onPin = { pin = it },
                                    onAsk = { askOnWake = it },
                                    onNext = { step = Step.LOOK })
                            }
                            Step.LOOK -> lookStep(look, first, onChange = { look = it }, onNext = { step = Step.PREFS })
                            Step.PREFS -> item { PrefsStep(vm, settings, look, first, onChange = { look = it }, onNext = { step = Step.DONE }) }
                            Step.DONE -> item {
                                Column {
                                    MenuRow("Start using the TV", { finish(false) }, Modifier.focusRequester(first), icon = Icons.Default.ArrowForward)
                                    MenuRow(
                                        "Finish and sign in to Jellyfin",
                                        { finish(true) },
                                        subtitle = "For ${shownPeople.firstOrNull { it.id == adminId }?.name ?: "the admin"}. Each profile signs in on its own.",
                                        icon = Icons.Default.Movie,
                                    )
                                    HintText(
                                        "${shownPeople.size} ${if (shownPeople.size == 1) "profile" else "profiles"} · " +
                                            "${look.layout.title} · ${look.wallpaper.title} · " +
                                            (if (pin.isNotEmpty()) "admin PIN on" else "no admin PIN"),
                                    )
                                }
                            }
                        }
                    }
                    LaunchedEffect(Unit) {
                        // The list lays out its rows after this runs, so try again for a few frames.
                        repeat(10) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(32) }
                    }
                }
            }
        }
    }
}

/** On a new install there is nothing to keep, so setup can't be skipped; run again, it can be left as it was. */
private fun LazyListScope.welcome(first: FocusRequester, canSkip: Boolean, onNext: () -> Unit, onSkip: () -> Unit) {
    item { MenuRow("Get started", onNext, Modifier.focusRequester(first), icon = Icons.Default.ArrowForward) }
    if (canSkip) item { MenuRow("Keep things as they are", onSkip, subtitle = "Leave setup without changing anything.") }
}

private fun LazyListScope.peopleStep(
    people: List<Profile>,
    first: FocusRequester,
    onEdit: (String) -> Unit,
    onAdd: () -> Unit,
    onNext: () -> Unit,
) {
    item { SectionLabel("Profiles") }
    if (people.isEmpty()) item { HintText("No profiles yet. Add one for each person who uses this TV, starting with yourself.") }
    people.forEachIndexed { i, p ->
        item(key = p.id) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(p.avatar(), 36.dp, Modifier.padding(start = 8.dp))
                Box(Modifier.weight(1f)) {
                    MenuRow(p.name.ifBlank { "Unnamed" }, { onEdit(p.id) }, if (i == 0) Modifier.focusRequester(first) else Modifier,
                        subtitle = "Change the name, color or picture", trailing = Trailing.Chevron)
                }
            }
        }
    }
    if (people.size < MaxProfiles) {
        item {
            MenuRow(if (people.isEmpty()) "Add your profile" else "Add a person", onAdd,
                if (people.isEmpty()) Modifier.focusRequester(first) else Modifier,
                icon = Icons.Default.Add, subtitle = "Up to $MaxProfiles profiles")
        }
    }
    item { Spacer(Modifier.height(16.dp)) }
    val ready = people.isNotEmpty() && people.none { it.name.isBlank() }
    item {
        MenuRow("Next", onNext, icon = Icons.Default.ArrowForward, enabled = ready,
            subtitle = when {
                people.isEmpty() -> "Add at least one profile first"
                !ready -> "Every profile needs a name"
                else -> null
            })
    }
}

@Composable
private fun PersonEditor(
    person: Profile,
    canRemove: Boolean,
    first: FocusRequester,
    onChange: (Profile) -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    fun askName() = promptText(context, "Name", person.name, "Name", name = true) { if (it.isNotBlank()) onChange(person.copy(name = it)) }
    // A brand-new person starts by typing their name.
    LaunchedEffect(person.id) { if (person.name.isBlank()) askName() }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MenuRow("Name", ::askName, Modifier.focusRequester(first), trailing = Trailing.Value(person.name.ifBlank { "Not set" }))
        SectionLabel("Color")
        ProfileColorPicker(person.color, { onChange(person.copy(color = it)) })
        SectionLabel("Picture")
        ProfileIconPicker(person.name, person.color, person.icon, { onChange(person.copy(icon = it)) })
        HintText("\"Initial\" shows the first letter, or the Jellyfin picture once the profile signs in.")
        Spacer(Modifier.height(8.dp))
        MenuRow("Done", onDone, enabled = person.name.isNotBlank(), subtitle = if (person.name.isBlank()) "Give this profile a name first" else null)
        if (canRemove) MenuRow("Remove", onRemove)
    }
}

@Composable
private fun AdminStep(
    people: List<Profile>,
    adminId: String,
    pin: String,
    askOnWake: Boolean,
    first: FocusRequester,
    onAdmin: (String) -> Unit,
    onPin: (String) -> Unit,
    onAsk: (Boolean) -> Unit,
    onNext: () -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel("Admin profile")
        people.forEachIndexed { i, p ->
            MenuRow(p.name, { onAdmin(p.id) }, if (i == 0) Modifier.focusRequester(first) else Modifier,
                trailing = Trailing.Radio(p.id == adminId))
        }
        SectionLabel("Admin PIN")
        MenuRow(
            if (pin.isEmpty()) "Set a PIN" else "Change the PIN",
            { askPin(context) { onPin(it) } },
            subtitle = "Asked before switching to the admin profile, so others can't change shared settings",
            trailing = Trailing.Value(if (pin.isEmpty()) "Off" else "On"),
        )
        if (pin.isNotEmpty()) MenuRow("Turn off the PIN", { onPin("") })
        if (people.size > 1) {
            SectionLabel("Profiles")
            MenuRow("Ask who's watching when the TV turns on", { onAsk(!askOnWake) }, trailing = Trailing.Toggle(askOnWake))
        }
        Spacer(Modifier.height(16.dp))
        MenuRow("Next", onNext, icon = Icons.Default.ArrowForward)
    }
}

/** Asks for a PIN of 4 to 8 digits. */
fun askPin(context: android.content.Context, title: String = "Admin PIN (4 to 8 digits)", onPin: (String) -> Unit) =
    promptText(context, title, number = true) { entered ->
        if (entered.length in 4..8 && entered.all { it.isDigit() }) onPin(entered)
        else if (entered.isNotEmpty()) android.widget.Toast.makeText(context, "A PIN is 4 to 8 digits", android.widget.Toast.LENGTH_SHORT).show()
    }

private fun LazyListScope.lookStep(look: SetupLook, first: FocusRequester, onChange: (SetupLook) -> Unit, onNext: () -> Unit) {
    item { SectionLabel("Layout") }
    LayoutStyle.entries.forEachIndexed { i, style ->
        item {
            MenuRow(style.title, { onChange(look.copy(layout = style)) }, if (i == 0) Modifier.focusRequester(first) else Modifier,
                subtitle = style.description, trailing = Trailing.Radio(look.layout == style))
        }
    }
    item { SectionLabel("Background") }
    Wallpaper.entries.forEach { w ->
        item { MenuRow(w.title, { onChange(look.copy(wallpaper = w)) }, trailing = Trailing.Radio(look.wallpaper == w)) }
    }
    item { SectionLabel("Accent color") }
    item { AccentPicker(look.accent) { onChange(look.copy(accent = it)) } }
    item { Spacer(Modifier.height(16.dp)) }
    item { MenuRow("Next", onNext, icon = Icons.Default.ArrowForward) }
}

@Composable
private fun PrefsStep(vm: LauncherViewModel, settings: LauncherSettings, look: SetupLook, first: FocusRequester, onChange: (SetupLook) -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel("Weather")
        MenuRow(
            "Town or city",
            {
                promptText(context, "Town or city for the weather", settings.weather.placeName, "Portland") { query ->
                    status = "Looking up…"
                    scope.launch { status = vm.setWeatherPlace(query) }
                }
            },
            Modifier.focusRequester(first),
            subtitle = status ?: "Shared by everyone. Leave it empty to use Home Assistant's weather.",
            trailing = Trailing.Value(settings.weather.placeName.ifBlank { "Not set" }),
        )
        TempUnit.entries.forEach { u ->
            MenuRow(u.title, { onChange(look.copy(unit = u)) },
                subtitle = if (u == TempUnit.AUTO) "From the TV's region" else null,
                trailing = Trailing.Radio(look.unit == u))
        }
        SectionLabel("Home screen")
        MenuRow("Show the clock", { onChange(look.copy(clock = !look.clock)) }, trailing = Trailing.Toggle(look.clock))
        MenuRow(
            "Screensaver",
            {
                val choices = AmbientConfig.IdleChoices
                onChange(look.copy(idleMinutes = choices[(choices.indexOf(look.idleMinutes) + 1).mod(choices.size)]))
            },
            subtitle = "A big clock over drifting movie artwork. Select to change when it starts.",
            trailing = Trailing.Value(if (look.idleMinutes == 0) "Never" else "After ${look.idleMinutes} min"),
        )
        Spacer(Modifier.height(16.dp))
        MenuRow("Next", onNext, icon = Icons.Default.ArrowForward)
    }
}

/** A tiny home screen in the chosen wallpaper and accent. */
@Composable
private fun LookPreview(look: SetupLook, who: Profile?) {
    Box(Modifier.width(420.dp).height(236.dp).clip(RoundedCornerShape(18.dp))) {
        FadingBackground(look.wallpaper.brush(), Modifier.matchParentSize())
        Box(Modifier.fillMaxSize().padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (look.clock) Text("9:41", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(Modifier.weight(1f))
            if (who != null) ProfileAvatar(who.avatar(), 26.dp)
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(look.layout.title, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(5) { i ->
                    Box(
                        Modifier.width(64.dp).height(38.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (i == 0) look.accent.color() else profileColor(i + 2).copy(alpha = 0.55f)),
                    )
                }
            }
        }
        }
    }
}

/** What the setup shows: the step, the profile being edited, and the people as they were then. */
private data class SetupView(val step: Step, val editing: String?, val people: List<Profile>)
