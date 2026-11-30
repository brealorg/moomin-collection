package no.mummi.samling.ui

import androidx.annotation.StringRes
import no.mummi.samling.R
import no.mummi.samling.ai.RecognitionException
import no.mummi.samling.data.Category
import no.mummi.samling.data.Condition
import no.mummi.samling.data.Season

@get:StringRes val Category.label: Int
    get() = when (this) {
        Category.Kopp -> R.string.category_kopp
        Category.MiniKopp -> R.string.category_mini
        Category.Bolle -> R.string.category_bolle
        Category.Tallerken -> R.string.category_tallerken
        Category.Kanne -> R.string.category_kanne
        Category.Sett -> R.string.category_sett
        Category.Annet -> R.string.category_annet
    }

@get:StringRes val Season.label: Int
    get() = when (this) {
        Season.Sommer -> R.string.season_sommer
        Season.Vinter -> R.string.season_vinter
    }

@get:StringRes val Condition.label: Int
    get() = when (this) {
        Condition.SomNy -> R.string.condition_som_ny
        Condition.MegetGod -> R.string.condition_meget_god
        Condition.God -> R.string.condition_god
        Condition.Slitt -> R.string.condition_slitt
    }


@get:StringRes val RecognitionException.Kind.message: Int
    get() = when (this) {
        RecognitionException.Kind.NoKey -> R.string.error_no_key
        RecognitionException.Kind.Auth -> R.string.error_auth
        RecognitionException.Kind.Limit -> R.string.error_limit
        RecognitionException.Kind.Network -> R.string.error_network
        RecognitionException.Kind.Refused -> R.string.error_refused
        RecognitionException.Kind.Busy -> R.string.error_busy
        RecognitionException.Kind.Incomplete -> R.string.error_incomplete
        RecognitionException.Kind.Other -> R.string.error_other
    }
