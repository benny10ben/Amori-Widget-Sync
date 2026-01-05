package com.ben.amori.widgets

import com.ben.amori.R

class ImageWidgetProvider : BaseImageWidgetProvider() {
    companion object {
        const val ACTION_UPDATE_IMAGE = "com.ben.amori.UPDATE_WIDGET_IMAGE"
        const val ACTION_CHANGE_IMAGE = "com.ben.amori.CHANGE_WIDGET_IMAGE"
    }

    override val layoutId = R.layout.image_widget_layout
    override val actionUpdateImage = ACTION_UPDATE_IMAGE
    override val actionChangeImage = ACTION_CHANGE_IMAGE
}