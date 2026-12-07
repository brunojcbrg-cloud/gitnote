package io.github.wiiznokes.gitnote.ui.screen.app

import android.util.Log
import androidx.compose.animation.ContentTransform
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import dev.olshevski.navigation.reimagined.AnimatedNavHost
import dev.olshevski.navigation.reimagined.NavAction
import dev.olshevski.navigation.reimagined.NavBackHandler
import dev.olshevski.navigation.reimagined.NavTransitionScope
import dev.olshevski.navigation.reimagined.NavTransitionSpec
import dev.olshevski.navigation.reimagined.navigate
import dev.olshevski.navigation.reimagined.pop
import dev.olshevski.navigation.reimagined.rememberNavController
import io.github.wiiznokes.gitnote.helper.NoteSaver
import io.github.wiiznokes.gitnote.data.StartupSyncState
import io.github.wiiznokes.gitnote.ui.destination.AppDestination
import io.github.wiiznokes.gitnote.ui.destination.EditParams
import io.github.wiiznokes.gitnote.ui.destination.SettingsDestination
import io.github.wiiznokes.gitnote.ui.model.EditType
import io.github.wiiznokes.gitnote.ui.screen.app.edit.EditScreen
import io.github.wiiznokes.gitnote.ui.screen.app.flashcard.FlashcardDeckScreen
import io.github.wiiznokes.gitnote.ui.screen.app.flashcard.FlashcardReviewScreen
import io.github.wiiznokes.gitnote.ui.screen.app.grid.GridScreen
import io.github.wiiznokes.gitnote.ui.screen.app.home.HomeScreen
import io.github.wiiznokes.gitnote.ui.screen.app.aulas.SendLessonScreen
import io.github.wiiznokes.gitnote.ui.screen.app.aulas.LessonHistoryScreen
import io.github.wiiznokes.gitnote.ui.screen.app.triade.TriadeScreen
import io.github.wiiznokes.gitnote.ui.screen.app.materials.MaterialsScreen
import io.github.wiiznokes.gitnote.agenda.AgendaScreen
import io.github.wiiznokes.gitnote.ui.screen.settings.SettingsNav
import io.github.wiiznokes.gitnote.ui.utils.crossFade
import io.github.wiiznokes.gitnote.ui.utils.slide


private const val TAG = "AppScreen"

@Composable
fun AppScreen(
    appDestination: AppDestination,
    openMaterialId: String? = null,
    onMaterialOpened: () -> Unit = {},
    openAgendaEventId: Long? = null,
    openAgendaCalendarId: Long? = null,
    openAgendaEventStart: Long? = null,
    onAgendaEventOpened: () -> Unit = {},
    onCloseRepo: () -> Unit,
    runtimeReadOnly: Boolean = false,
    syncRevision: Long = 0L,
    startupSyncState: StartupSyncState = StartupSyncState.Idle,
    onSyncNow: () -> Unit = {},
) {

    val initialBackstack: List<AppDestination> = rememberSaveable {
        buildList {
            add(appDestination)

            if (NoteSaver.isEditUnsaved()) {
                val saveInfo = NoteSaver.getSaveState()
                if (saveInfo == null) {
                    Log.d(TAG, "can't retrieve the last saved note state")
                } else {
                    Log.d(TAG, "launch as EDIT_IS_UNSAVED")
                    // Com a Home como entrada, sem isto o "voltar" da nota nao salva
                    // cairia na Home em vez da lista de notas, como era antes.
                    if (appDestination is AppDestination.Home) {
                        add(AppDestination.Grid)
                    }
                    add(
                        AppDestination.Edit(
                            EditParams.Saved(
                                note = saveInfo.previousNote,
                                editType = saveInfo.editType,
                                name = saveInfo.name,
                                content = saveInfo.content
                            )
                        )
                    )
                }
            }
        }
    }


    val navController =
        rememberNavController(initialBackstack)

    LaunchedEffect(openMaterialId) {
        if (openMaterialId != null) {
            navController.navigate(AppDestination.Materials(openMaterialId))
            onMaterialOpened()
        }
    }

    LaunchedEffect(openAgendaEventId, openAgendaCalendarId) {
        if (openAgendaEventId != null) {
            navController.navigate(AppDestination.Agenda(openAgendaEventId, openAgendaCalendarId, openAgendaEventStart))
            onAgendaEventOpened()
        }
    }

    NavBackHandler(navController)

    AnimatedNavHost(
        controller = navController,
        transitionSpec = AppNavTransitionSpec
    ) {
        when (it) {

            is AppDestination.Home -> {
                HomeScreen(
                    onNotesClick = {
                        navController.navigate(AppDestination.Grid)
                    },
                    onFlashcardsClick = {
                        navController.navigate(AppDestination.FlashcardDecks)
                    },
                    onSendLessonClick = {
                        navController.navigate(AppDestination.SendLesson)
                    },
                    onLessonHistoryClick = {
                        navController.navigate(AppDestination.LessonHistory)
                    },
                    onSettingsClick = {
                        navController.navigate(
                            AppDestination.Settings(
                                SettingsDestination.Main
                            )
                        )
                    },
                    onTriadeClick = {
                        navController.navigate(AppDestination.Triade)
                    },
                    onMaterialsClick = {
                        navController.navigate(AppDestination.Materials())
                    },
                    onAgendaClick = { navController.navigate(AppDestination.Agenda()) },
                )
            }

            is AppDestination.SendLesson -> SendLessonScreen(onBack = { navController.pop() })

            is AppDestination.LessonHistory -> LessonHistoryScreen(onBack = { navController.pop() })

            is AppDestination.Triade -> TriadeScreen(onBack = { navController.pop() })

            is AppDestination.Agenda -> AgendaScreen(
                onBack = { navController.pop() },
                eventId = it.eventId,
                calendarId = it.calendarId,
                eventStart = it.eventStart,
                runtimeReadOnly = runtimeReadOnly,
            )

            is AppDestination.Materials -> MaterialsScreen(
                onBack = { navController.pop() },
                initialMaterialId = it.initialMaterialId,
            )

            is AppDestination.Grid -> {
                GridScreen(
                    onSettingsClick = {
                        navController.navigate(
                            AppDestination.Settings(
                                SettingsDestination.Main
                            )
                        )
                    },
                    onSyncClick = {
                        navController.navigate(
                            AppDestination.Settings(SettingsDestination.Sync)
                        )
                    },
                    onEditClick = { note, editType ->
                        navController.navigate(AppDestination.Edit(EditParams.Idle(note.relativePath, editType)))
                    },
                )
            }

            is AppDestination.FlashcardDecks -> FlashcardDeckScreen(
                onBack = { navController.pop() },
                onReview = { deckPath, folderPath ->
                    navController.navigate(AppDestination.FlashcardReview(deckPath, folderPath))
                },
            )

            is AppDestination.FlashcardReview -> FlashcardReviewScreen(
                deckPath = it.deckPath,
                folderPath = it.folderPath,
                onBack = { navController.pop() },
                onOpenNote = { note, section ->
                    navController.navigate(
                        AppDestination.Edit(EditParams.Idle(note.relativePath, EditType.Update, section))
                    )
                },
            )

            is AppDestination.Edit -> EditScreen(
                editParams = it.params,
                runtimeReadOnly = runtimeReadOnly,
                syncRevision = syncRevision,
                onFinished = {
                    navController.pop()
                },
                onOpenNote = { note, section ->
                    navController.navigate(
                        AppDestination.Edit(EditParams.Idle(note.relativePath, EditType.Update, section))
                    )
                },
            )

            is AppDestination.Settings -> SettingsNav(
                onBackClick = { navController.pop() },
                destination = it.settingsDestination,
                onCloseRepo = onCloseRepo,
                startupSyncState = startupSyncState,
                syncRevision = syncRevision,
                onSyncNow = onSyncNow,
            )
        }
    }
}

private object AppNavTransitionSpec : NavTransitionSpec<AppDestination> {

    override fun NavTransitionScope.getContentTransform(
        action: NavAction,
        from: AppDestination,
        to: AppDestination
    ): ContentTransform {

        return when (from) {
            AppDestination.Home -> crossFade()
            AppDestination.SendLesson,
            AppDestination.LessonHistory,
            AppDestination.Triade,
            is AppDestination.Agenda -> crossFade()
            is AppDestination.Materials -> crossFade()
            is AppDestination.Edit -> crossFade()
            AppDestination.Grid -> {
                if (to is AppDestination.Settings) {
                    slide()
                } else {
                    crossFade()
                }
            }

            AppDestination.FlashcardDecks,
            is AppDestination.FlashcardReview -> crossFade()

            is AppDestination.Settings -> slide(backWard = true)
        }
    }
}

