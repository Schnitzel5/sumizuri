package com.sumizuri.app.ui.text

import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.chapter_filter_unread
import com.sumizuri.app.shared.resources.chapter_menu_mark_all_read
import com.sumizuri.app.shared.resources.chapter_menu_mark_all_unread
import com.sumizuri.app.shared.resources.download_unread
import com.sumizuri.app.shared.resources.download_unwatched
import com.sumizuri.app.shared.resources.filter_unread
import com.sumizuri.app.shared.resources.filter_unwatched
import com.sumizuri.app.shared.resources.mark_all_unwatched
import com.sumizuri.app.shared.resources.mark_all_watched
import com.sumizuri.app.shared.resources.mark_below_watched
import com.sumizuri.app.shared.resources.mark_unwatched
import com.sumizuri.app.shared.resources.mark_watched
import com.sumizuri.app.shared.resources.pick_read
import com.sumizuri.app.shared.resources.pick_unread
import com.sumizuri.app.shared.resources.pick_unwatched
import com.sumizuri.app.shared.resources.player_episode_watched
import com.sumizuri.app.shared.resources.player_episodes
import com.sumizuri.app.shared.resources.selection_mark_below
import com.sumizuri.app.shared.resources.selection_mark_read
import com.sumizuri.app.shared.resources.selection_mark_unread
import com.sumizuri.app.shared.resources.source_missing_notice
import com.sumizuri.app.shared.resources.source_missing_notice_video
import com.sumizuri.app.shared.resources.source_off_notice
import com.sumizuri.app.shared.resources.source_off_notice_video
import com.sumizuri.app.shared.resources.title_continue_watched
import com.sumizuri.app.shared.resources.title_info_progress
import com.sumizuri.app.shared.resources.title_info_progress_watched
import com.sumizuri.app.shared.resources.title_mark_read
import com.sumizuri.app.shared.resources.title_mark_unread
import com.sumizuri.app.shared.resources.title_read_progress
import com.sumizuri.app.shared.resources.title_view_chapters
import com.sumizuri.app.shared.resources.updates_marked
import com.sumizuri.app.shared.resources.updates_marked_watched
import org.jetbrains.compose.resources.StringResource

// The words about reading as they are said for videos, which are watched. Words that fit both, and those of every other kind, stay as they are.
internal fun StringResource.forKind(kind: Kind?): StringResource = if (kind != Kind.Anime) {
    this
} else {
    when (this) {
        Res.string.pick_read -> Res.string.player_episode_watched
        Res.string.pick_unread -> Res.string.pick_unwatched
        Res.string.filter_unread, Res.string.chapter_filter_unread -> Res.string.filter_unwatched
        Res.string.title_mark_read, Res.string.selection_mark_read -> Res.string.mark_watched
        Res.string.title_mark_unread, Res.string.selection_mark_unread -> Res.string.mark_unwatched
        Res.string.selection_mark_below -> Res.string.mark_below_watched
        Res.string.chapter_menu_mark_all_read -> Res.string.mark_all_watched
        Res.string.chapter_menu_mark_all_unread -> Res.string.mark_all_unwatched
        Res.string.download_unread -> Res.string.download_unwatched
        Res.string.title_info_progress -> Res.string.title_info_progress_watched
        Res.string.updates_marked -> Res.string.updates_marked_watched
        Res.string.title_view_chapters -> Res.string.player_episodes
        Res.string.title_read_progress -> Res.string.title_continue_watched
        Res.string.source_missing_notice -> Res.string.source_missing_notice_video
        Res.string.source_off_notice -> Res.string.source_off_notice_video
        else -> this
    }
}
