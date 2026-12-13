package dev.frost819.newbv.app.viewmodel.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.VideoInfoRepository
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class VideoListViewModel
    @Inject
    constructor(
        videoInfoRepository: VideoInfoRepository,
    ) : ViewModel() {
        val videoListState =
            combine(videoInfoRepository.videoList, videoInfoRepository.videoDetail) { list, detail ->
                VideoListState(list, detail?.aid, detail?.relatedVideos.orEmpty())
            }.stateIn(viewModelScope, SharingStarted.Eagerly, VideoListState())
    }

data class VideoListState(
    val videoList: List<VideoListItem> = emptyList(),
    val relatedAid: Long? = null,
    private val relatedVideos: List<RelatedVideo> = emptyList(),
) {
    fun relatedFor(aid: Long): List<RelatedVideo> = if (aid == relatedAid) relatedVideos else emptyList()
}
