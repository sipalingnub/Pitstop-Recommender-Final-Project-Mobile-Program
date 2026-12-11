package com.example.pitstoprecommender.presentation.components

import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.domain.model.PitstopCategory

fun PitstopCategory.iconRes(): Int = when (this) {
    PitstopCategory.REST -> R.drawable.ic_cat_rest_area
    PitstopCategory.FOOD -> R.drawable.ic_cat_food_drink
    PitstopCategory.SCENIC -> R.drawable.ic_cat_viewpoint
    PitstopCategory.PHOTO -> R.drawable.ic_cat_photo_spot
    PitstopCategory.ATTRACTION -> R.drawable.ic_cat_attraction
    PitstopCategory.FACILITY -> R.drawable.ic_cat_travel_facility
    PitstopCategory.MINIMARKET -> R.drawable.ic_cat_minimarket
}

fun PitstopCategory.whiteIconRes(): Int = when (this) {
    PitstopCategory.REST -> R.drawable.ic_cat_rest_area_white
    PitstopCategory.FOOD -> R.drawable.ic_cat_food_drink_white
    PitstopCategory.SCENIC -> R.drawable.ic_cat_viewpoint_white
    PitstopCategory.PHOTO -> R.drawable.ic_cat_photo_spot_white
    PitstopCategory.ATTRACTION -> R.drawable.ic_cat_attraction_white
    PitstopCategory.FACILITY -> R.drawable.ic_cat_travel_facility_white
    PitstopCategory.MINIMARKET -> R.drawable.ic_cat_minimarket_white
}