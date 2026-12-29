package com.projectpillbox.app.feature.profile

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.projectpillbox.app.feature.profile.presentation.ProfileEditorState
import com.projectpillbox.app.feature.profile.presentation.ProfilePage
import java.time.LocalDate

@Preview(widthDp = 390, heightDp = 844, name = "Mi perfil")
@Composable
private fun PersonalProfilePreview() {
    ProfilePage(
        ProfileEditorState(
            saved = PersonalProfile(),
            draft = PersonalInfo("Sofía", "Herrera", LocalDate.of(1998, 6, 12), Gender.Female),
        ),
        "sofia@example.com",
    ) {}
}

@Preview(widthDp = 320, heightDp = 680, name = "Perfil nuevo")
@Composable
private fun EmptyProfilePreview() {
    ProfilePage(ProfileEditorState(saved = PersonalProfile()), "demo@example.com") {}
}
