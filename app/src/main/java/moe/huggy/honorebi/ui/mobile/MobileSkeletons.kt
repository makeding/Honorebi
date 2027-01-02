package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.components.rememberSkeletonPulseAlpha
import com.beeregg2001.komorebi.ui.onair.OnAirWeekdayColors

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
    androidx.compose.runtime.key(list) {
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
    val weekdays = stringArrayResource(R.array.onair_weekdays).toList()
    val cardBorder = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    Column(
        modifier = modifier
            .fillMaxSize()
            .horizontalScroll(rememberScrollState(), enabled = false)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 7-column weekday headers matching MobileOnAirScreen
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            weekdays.forEachIndexed { dayIndex, dayLabel ->
                val dayColor = OnAirWeekdayColors[dayIndex % OnAirWeekdayColors.size]
                Surface(
                    modifier = Modifier.width(164.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = dayColor,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            dayLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(28.dp, 18.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.22f)),
                        )
                    }
                }
            }
        }
        // 5 rows of 164dp 16:10 overlay cards matching OnAirWebStyleCard
        repeat(5) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(weekdays.size) {
                    Surface(
                        modifier = Modifier.width(164.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = cardBorder,
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
                            // Top-right broadcast time pill
                            MobileSkeletonBox(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(44.dp, 20.dp),
                                alpha = pulse,
                                shape = RoundedCornerShape(4.dp),
                            )
                            // Bottom title + episode status + channel logo
                            Column(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 7.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MobileSkeletonBox(
                                    modifier = Modifier.fillMaxWidth(0.84f).height(11.dp),
                                    alpha = pulse,
                                    shape = RoundedCornerShape(3.dp),
                                )
                                MobileSkeletonBox(
                                    modifier = Modifier.fillMaxWidth(0.56f).height(11.dp),
                                    alpha = pulse,
                                    shape = RoundedCornerShape(3.dp),
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    MobileSkeletonBox(
                                        modifier = Modifier.width(54.dp).height(9.dp),
                                        alpha = pulse,
                                        shape = RoundedCornerShape(3.dp),
                                    )
                                    Spacer(Modifier.weight(1f))
                                    MobileSkeletonBox(
                                        modifier = Modifier.size(30.dp, 18.dp),
                                        alpha = pulse,
                                        shape = RoundedCornerShape(3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MobileGuideSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(modifier.fillMaxSize()) {
        // Control bar matching MobileGuide (3 dropdown pills + Now icon button)
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MobileSkeletonBox(
                modifier = Modifier.weight(1f).height(34.dp),
                alpha = pulse,
                shape = RoundedCornerShape(8.dp),
            )
            MobileSkeletonBox(
                modifier = Modifier.weight(1.1f).height(34.dp),
                alpha = pulse,
                shape = RoundedCornerShape(8.dp),
            )
            MobileSkeletonBox(
                modifier = Modifier.weight(1f).height(34.dp),
                alpha = pulse,
                shape = RoundedCornerShape(8.dp),
            )
            MobileSkeletonBox(
                modifier = Modifier.size(34.dp),
                alpha = pulse,
                shape = RoundedCornerShape(17.dp),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        // Sticky channel header row matching GuideGrid (44dp height, logo + channel name)
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(34.dp))
            repeat(3) {
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MobileSkeletonBox(Modifier.size(38.dp, 22.dp), alpha = pulse, shape = RoundedCornerShape(3.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        MobileSkeletonBox(Modifier.fillMaxWidth(0.45f).height(8.dp), alpha = pulse, shape = RoundedCornerShape(2.dp))
                        MobileSkeletonBox(Modifier.fillMaxWidth(0.85f).height(10.dp), alpha = pulse, shape = RoundedCornerShape(2.dp))
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        // Tight timetable grid matching GuideGrid cells
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            listOf(96.dp, 124.dp, 88.dp, 112.dp, 96.dp).forEach { rowHeight ->
                Row(
                    Modifier.fillMaxWidth().height(rowHeight),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        Modifier.width(32.dp).fillMaxHeight().padding(top = 6.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        MobileSkeletonBox(Modifier.width(18.dp).height(12.dp), alpha = pulse, shape = RoundedCornerShape(2.dp))
                    }
                    repeat(3) {
                        Surface(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.32f).height(9.dp), alpha = pulse, shape = RoundedCornerShape(2.dp))
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.9f).height(12.dp), alpha = pulse, shape = RoundedCornerShape(3.dp))
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.68f).height(10.dp), alpha = pulse, shape = RoundedCornerShape(3.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MobileJellyfinSkeleton(
    grid: Boolean = true,
    posters: Boolean = true,
    music: Boolean = false,
    hub: Boolean = false,
    artists: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val pulse = rememberSkeletonPulseAlpha()
    if (hub) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            userScrollEnabled = false,
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(3) {
                        MobileSkeletonBox(
                            modifier = Modifier.width(108.dp).height(44.dp),
                            alpha = pulse,
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                }
            }
            items(3) { shelfIndex ->
                val isArtistShelf = shelfIndex == 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MobileSkeletonBox(Modifier.width(120.dp).height(20.dp), alpha = pulse)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        repeat(3) {
                            Column(Modifier.width(if (shelfIndex == 0) 168.dp else 136.dp)) {
                                MobileSkeletonBox(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                    alpha = pulse,
                                    shape = if (isArtistShelf) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(12.dp),
                                )
                                Spacer(Modifier.height(6.dp))
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.82f).height(13.dp), alpha = pulse)
                                Spacer(Modifier.height(4.dp))
                                MobileSkeletonBox(Modifier.fillMaxWidth(0.54f).height(10.dp), alpha = pulse)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(144.dp),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            userScrollEnabled = false,
        ) {
            items(8) {
                Column(Modifier.fillMaxWidth()) {
                    MobileSkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(if (posters) 2f / 3f else 1f),
                        alpha = pulse,
                        shape = if (artists) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(12.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.84f).height(13.dp), alpha = pulse)
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.46f).height(10.dp), alpha = pulse)
                        }
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            MobileSkeletonBox(Modifier.size(18.dp, 4.dp), alpha = pulse, shape = RoundedCornerShape(2.dp))
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            userScrollEnabled = false,
        ) {
            items(8) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MobileSkeletonBox(
                        Modifier.size(if (music) 56.dp else 108.dp, if (music) 56.dp else 64.dp),
                        alpha = pulse,
                        shape = RoundedCornerShape(8.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MobileSkeletonBox(Modifier.fillMaxWidth(0.78f).height(14.dp), alpha = pulse)
                        MobileSkeletonBox(Modifier.fillMaxWidth(0.45f).height(11.dp), alpha = pulse)
                    }
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        MobileSkeletonBox(Modifier.size(18.dp, 4.dp), alpha = pulse, shape = RoundedCornerShape(2.dp))
                    }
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
        // Device list cards matching MobileRemote
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(2) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MobileSkeletonBox(Modifier.size(22.dp), alpha = pulse, shape = RoundedCornerShape(4.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.48f).height(14.dp), alpha = pulse)
                            MobileSkeletonBox(Modifier.fillMaxWidth(0.28f).height(11.dp), alpha = pulse)
                        }
                    }
                }
            }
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
