package com.ben.amori.widgets

import com.ben.amori.R

class ImageWidgetProvider4x2 : BaseImageWidgetProvider() {
    companion object {
        const val ACTION_UPDATE_IMAGE = "com.ben.amori.UPDATE_WIDGET_IMAGE_4x2"
        const val ACTION_CHANGE_IMAGE = "com.ben.amori.CHANGE_WIDGET_IMAGE_4x2"
    }

    override val layoutId = R.layout.image_widget_4x2
    override val actionUpdateImage = ACTION_UPDATE_IMAGE
    override val actionChangeImage = ACTION_CHANGE_IMAGE
}