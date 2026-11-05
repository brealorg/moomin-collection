package no.mummi.samling.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import no.mummi.samling.R

/** Wishlist heart: filled when the item is on the wishlist. */
@Composable
fun WishHeart(wished: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (wished) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(if (wished) R.string.wish_remove else R.string.wish_add),
        )
    }
}
