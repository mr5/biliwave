package dev.frost819.newbv.app.viewmodel.settings

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.player.WidevineConfig
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import dev.frost819.newbv.player.probeWidevine
import javax.inject.Inject

@HiltViewModel
class WidevineDiagnosticViewModel
    @Inject
    constructor(
        private val factory: ExoPlayerFactory,
    ) : ViewModel() {
        suspend fun probe(config: WidevineConfig): Map<String, String> = probeWidevine(factory.client, config)
    }
