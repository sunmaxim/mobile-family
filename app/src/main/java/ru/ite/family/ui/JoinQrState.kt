package ru.ite.family.ui

import ru.ite.family.data.sync.JoinLinkResponse

/** Состояние окна «QR для подключения телефона». */
data class JoinQrState(
    val loading: Boolean = false,
    val link: JoinLinkResponse? = null,
    val error: String? = null,
)
