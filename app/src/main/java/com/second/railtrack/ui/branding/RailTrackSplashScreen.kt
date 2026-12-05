package com.second.railtrack.ui.branding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.second.railtrack.R

@Composable
internal fun RailTrackSplashScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(colorResource(R.color.railtrack_launch_background)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.railtrack_splash_art),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Image(
            painter = painterResource(R.drawable.railtrack_logo),
            contentDescription = null,
            modifier = Modifier.size(156.dp)
        )
        Text(
            text = stringResource(R.string.app_name),
            modifier = Modifier.offset(y = 76.dp),
            style = MaterialTheme.typography.headlineMedium,
            color = Color(0xFFFFF4DE),
            fontWeight = FontWeight.SemiBold
        )
    }
}
