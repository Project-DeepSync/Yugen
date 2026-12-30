// Adapted from Lemon MTL, Copyright 2026 finnuen (Apache-2.0).
// Yugen uses private model files and returns reader-space boxes instead of editor layers.
package org.koitharu.kotatsu.reader.ui.lemon

internal data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

internal enum class Model(val filename: String, val bytes: Long, val hash: String, val path: String? = null) {
    TEXT("animetext_yolo12n.onnx", 10502045L, "1964b71a8ff4f12920ac4fba9abde57ed7b0ef5c41bd50a78df85b7dc19c2e14"),
    BUBBLE("comic_text_bubble_detector_int8.onnx", 11120765L, "5fe9e4f576e49d4e7e8b0e029d6d3cdc252abd4694113e1cae120e62c931ea79"),
    OCR("charspot_nano.onnx", 6926056L, "f4fc3f4d59f982f050dd4f57bde0e8d7335041a224c3813a5dfbc20c34b0e28c"),
    VOCAB("charspot_nano_vocab.json", 48538L, "9f1059427b54216c869dbf1244157f86bef74b1a0061c46a6001402c6f0c1dbf"),
    REPAIR("hayai_inpaint_nano_512.onnx", 9198267L, "77780a305b84485df69eac2405fff715efd3ba36bef94ccec552dcda44197f4e"),
    PADDLE_DETECT("ch_PP-OCRv5_det_mobile.onnx", 4819576L, "4d97c44a20d30a81aad087d6a396b08f786c4635742afc391f6621f5c6ae78ae", "det"),
    PADDLE_LATIN("latin_PP-OCRv5_rec_mobile.onnx", 7904513L, "b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a", "rec"),
    PADDLE_KOREAN("korean_PP-OCRv5_rec_mobile.onnx", 13488748L, "cd6e2ea50f6943ca7271eb8c56a877a5a90720b7047fe9c41a2e541a25773c9b", "rec"),
    PADDLE_CJK("ch_PP-OCRv5_rec_mobile.onnx", 16631306L, "5825fc7ebf84ae7a412be049820b4d86d77620f204a041697b0494669b1742c5", "rec"),
    ;

    companion object {
        fun paddleModels(language: String): List<Model>? =
            if (language == "auto") listOf(PADDLE_LATIN, PADDLE_KOREAN, PADDLE_CJK)
            else paddle(language)?.let { listOf(it) }

        fun paddle(language: String): Model? = when (language.substringBefore('-')) {
            "ko" -> PADDLE_KOREAN
            "zh", "ja" -> PADDLE_CJK
            "es", "en", "fr", "it", "de", "pt", "nl", "pl", "tr", "id", "vi", "ca", "ro", "sv" -> PADDLE_LATIN
            else -> null
        }
    }
}
