package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.AvatarCacheStrategy
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AvatarCacheStrategyTest {
    @Test
    fun `only Träwelling profile pictures count as avatars`() {
        assertTrue(AvatarCacheStrategy.isAvatar("https://traewelling.de/@lptp1/picture"))
        assertTrue(AvatarCacheStrategy.isAvatar("https://traewelling.de/storage/avatars/abc.png"))
        assertFalse(AvatarCacheStrategy.isAvatar("https://traewelling.de/api/v1/dashboard"))
        assertFalse(AvatarCacheStrategy.isAvatar("https://upload.wikimedia.org/x/picture"))
        assertFalse(AvatarCacheStrategy.isAvatar("not a url"))
    }
}
