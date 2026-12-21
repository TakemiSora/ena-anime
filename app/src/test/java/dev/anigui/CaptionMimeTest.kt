package dev.anigui

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptionMimeTest {
    @Test fun identifiesSubtitleContentEvenWhenTheProviderLabelIsWrong() {
        assertEquals(MimeTypes.TEXT_SSA, captionMime("\uFEFF[Script Info]\nTitle: episode", MimeTypes.TEXT_VTT))
        assertEquals(MimeTypes.TEXT_VTT, captionMime("WEBVTT\n\n00:00:01.000 --> 00:00:02.000", MimeTypes.TEXT_SSA))
        assertEquals(MimeTypes.APPLICATION_SUBRIP, captionMime("1\n00:00:01,000 --> 00:00:02,000", MimeTypes.TEXT_VTT))
        assertEquals(MimeTypes.APPLICATION_TTML, captionMime("<?xml version=\"1.0\"?><tt/>", MimeTypes.TEXT_VTT))
    }

    @Test fun keepsDeclaredMimeForUnknownText() {
        assertEquals(MimeTypes.TEXT_VTT, captionMime("unrecognized subtitle text", MimeTypes.TEXT_VTT))
    }
}
