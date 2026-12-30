package app.dozeoff.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.ThemeChoice

/** Each preview is drawn once per theme. The other screens are reached with the interactive mode. */
class Themes : PreviewParameterProvider<ThemeChoice> {
    override val values = sequenceOf(ThemeChoice.LIGHT, ThemeChoice.DARK, ThemeChoice.BLACK)
}

@Preview(widthDp = 393, heightDp = 852, locale = "es")
private annotation class Phone

@Composable
private fun Show(saved: Saved, access: Map<Access, AccessState> = Access.entries.associateWith { AccessState.GRANTED }) {
    val fake = remember { FakeDozeoff(saved, access, Samples.guide) }
    DozeoffRoot(fake, onTestWarning = {})
}

@Phone @Composable private fun Home(@PreviewParameter(Themes::class) theme: ThemeChoice) = Show(Samples.saved(theme = theme))
@Phone @Composable private fun HomeWithoutPermissions(@PreviewParameter(Themes::class) theme: ThemeChoice) = Show(Samples.saved(theme = theme), Samples.someMissing)
@Phone @Composable private fun Running(@PreviewParameter(Themes::class) theme: ThemeChoice) = Show(Samples.saved(Samples.running(), theme))
@Phone @Composable private fun Executing(@PreviewParameter(Themes::class) theme: ThemeChoice) = Show(Samples.saved(Samples.executing(), theme))
@Phone @Composable private fun Finished(@PreviewParameter(Themes::class) theme: ThemeChoice) = Show(Samples.saved(Samples.finished(), theme))
@Phone @Composable private fun Missed(@PreviewParameter(Themes::class) theme: ThemeChoice) = Show(Samples.saved(Samples.missed(), theme))

@Phone @Composable
private fun Welcome(@PreviewParameter(Themes::class) theme: ThemeChoice) =
    Show(Samples.saved(theme = theme).let { it.copy(settings = it.settings.copy(welcomed = false)) }, Samples.someMissing)

/** Always dark: it appears in a bedroom at night. */
@Phone @Composable
private fun Question(@PreviewParameter(Themes::class) theme: ThemeChoice) {
    val fake = remember { FakeDozeoff(Samples.saved(Samples.running(asking = true), theme)) }
    WarningScreen(fake) {}
}

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f, locale = "es", group = "limits") @Composable
private fun BigLetters() = Show(Samples.saved(Samples.running()))

@Preview(widthDp = 852, heightDp = 393, locale = "es", group = "limits") @Composable
private fun Lying() = Show(Samples.saved(Session.Idle))
