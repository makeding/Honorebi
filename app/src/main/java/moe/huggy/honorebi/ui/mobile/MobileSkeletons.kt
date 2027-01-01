package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.ui.components.rememberSkeletonPulseAlpha

@Composable
internal fun MobileSkeletonBox(
    modifier: Modifier = Modifier,
    alpha: Float = rememberSkeletonPulseAlpha(),
    shape: Shape = RoundedCornerShape(6.dp),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)),
    )
}

@Composable
internal fun MobileLiveCatalogueSkeleton(
    includeTabStrip: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(modifier.fillMaxSize()) {
        if (includeTabStrip) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(44.dp, 40.dp, 46.dp, 52.dp).forEach { width ->
                    MobileSkeletonBox(
                        modifier = Modifier.size(width, 14.dp),
                        alpha = pulse,
                        shape = RoundedCornerShape(4.dp),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(320.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = false,
        ) {
            items(8) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MobileSkeletonBox(
                                    modifier = Modifier.size(44.dp, 25.dp),
                                    alpha = pulse,
                                    shape = RoundedCornerShape(4.dp),
                                )
                                Column(
                                    Modifier.weight(1f).padding(start = 10.dp, end = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    MobileSkeletonBox(Modifier.fillMaxWidth(0.55f).height(14.dp), alpha = pulse)
                                    MobileSkeletonBox(Modifier.fillMaxWidth(0.28f).height(10.dp), alpha = pulse)
                                }
                                MobileSkeletonBox(
                                    modifier = Modifier.size(20.dp),
                                    alpha = pulse,
                                    shape = RoundedCornerShape(10.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.86f).height(15.dp), alpha = pulse)
                            Spacer(Modifier.height(6.dp))
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.35f).height(11.dp), alpha = pulse)
                            Spacer(Modifier.height(8.dp))
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.95f).height(11.dp), alpha = pulse)
                            Spacer(Modifier.height(4.dp))
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.72f).height(11.dp), alpha = pulse)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MobileSkeletonBox(Modifier.size(30.dp, 13.dp), alpha = pulse, shape = RoundedCornerShape(3.dp))
                                MobileSkeletonBox(Modifier.weight(1f).height(12.dp), alpha = pulse)
                                MobileSkeletonBox(Modifier.size(34.dp, 11.dp), alpha = pulse)
                            }
                        }
                        MobileSkeletonBox(
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            alpha = pulse * 0.7f,
                            shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MobileRecordingsSkeleton(
    list: Boolean,
    modifier: Modifier = Modifier,
) {
    val pulse = rememberSkeletonPulseAlpha()
    LazyVerticalGrid(
        columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(170.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (list) 8.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false,
    ) {
        items(if (list) 8 else 10) {
            if (list) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MobileSkeletonBox(Modifier.size(124.dp, 70.dp), alpha = pulse, shape = RoundedCornerShape(6.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.9f).height(14.dp), alpha = pulse)
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.65f).height(14.dp), alpha = pulse)
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.45f).height(11.dp), alpha = pulse)
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSkeletonBox(
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        alpha = pulse,
                        shape = RoundedCornerShape(8.dp),
                    )
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.92f).height(13.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.6f).height(13.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.48f).height(10.dp), alpha = pulse)
                }
            }
        }
    }
}

@Composable
internal fun MobileSeriesSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false,
    ) {
        items(8) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MobileSkeletonBox(Modifier.size(104.dp, 58.dp), alpha = pulse, shape = RoundedCornerShape(6.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MobileSkeletonBox(Modifier.fillMaxWidth(0.82f).height(14.dp), alpha = pulse)
                        MobileSkeletonBox(Modifier.fillMaxWidth(0.46f).height(11.dp), alpha = pulse)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MobileReservationsSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false,
    ) {
        items(7) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MobileSkeletonBox(Modifier.size(36.dp, 20.dp), alpha = pulse, shape = RoundedCornerShape(3.dp))
                        MobileSkeletonBox(Modifier.width(120.dp).height(12.dp), alpha = pulse)
                    }
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.88f).height(15.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.45f).height(12.dp), alpha = pulse)
                }
            }
        }
    }
}

@Composable
internal fun MobileOnAirSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(10) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    MobileSkeletonBox(
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        alpha = pulse,
                        shape = RoundedCornerShape(6.dp),
                    )
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.88f).height(13.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.55f).height(11.dp), alpha = pulse)
                }
            }
        }
    }
}

@Composable
internal fun MobileGuideSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) {
                MobileSkeletonBox(
                    modifier = Modifier.weight(1f).height(34.dp),
                    alpha = pulse,
                    shape = RoundedCornerShape(8.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.width(26.dp))
            repeat(3) {
                MobileSkeletonBox(
                    modifier = Modifier.weight(1f).height(34.dp),
                    alpha = pulse,
                    shape = RoundedCornerShape(6.dp),
                )
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(96.dp, 128.dp, 88.dp, 112.dp).forEach { rowHeight ->
                Row(
                    Modifier.fillMaxWidth().height(rowHeight),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MobileSkeletonBox(Modifier.width(26.dp).height(14.dp), alpha = pulse)
                    repeat(3) {
                        Surface(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.45f).height(10.dp), alpha = pulse)
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.9f).height(13.dp), alpha = pulse)
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.7f).height(11.dp), alpha = pulse)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MobileJellyfinSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false,
    ) {
        items(8) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MobileSkeletonBox(Modifier.size(72.dp, 48.dp), alpha = pulse, shape = RoundedCornerShape(6.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.75f).height(14.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.42f).height(11.dp), alpha = pulse)
                }
            }
        }
    }
}

@Composable
internal fun MobileRemoteSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MobileSkeletonBox(Modifier.size(96.dp, 36.dp), alpha = pulse, shape = RoundedCornerShape(10.dp))
            MobileSkeletonBox(Modifier.size(84.dp, 36.dp), alpha = pulse, shape = RoundedCornerShape(10.dp))
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MobileSkeletonBox(Modifier.size(48.dp), alpha = pulse, shape = RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.32f).height(11.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.78f).height(15.dp), alpha = pulse)
                    MobileSkeletonBox(Modifier.fillMaxWidth(0.52f).height(12.dp), alpha = pulse)
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(4) { idx ->
                    MobileSkeletonBox(
                        Modifier.size(if (idx == 1) 48.dp else 36.dp),
                        alpha = pulse,
                        shape = RoundedCornerShape(24.dp),
                    )
                }
            }
        }
    }
}
