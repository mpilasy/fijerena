package org.njarasoa.fijerena.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.network.tmdb.ChartRank
import org.njarasoa.fijerena.core.network.tmdb.TmdbChartPages
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.home.ChartRows

/**
 * "#7 in Trending Films": the title's place in the Trending, Top Rated or Popular chart, for the line above
 * a detail screen's title. Null while unknown, and for a title in neither chart or past the chart
 * pages read: this asks no one, it reads what Home already stored.
 */
@Composable
fun rememberChartRankLine(
    tmdbId: String?,
    contentType: String,
): String? {
    val context = LocalContext.current.applicationContext
    val rank by produceState<ChartRank?>(initialValue = null, tmdbId, contentType) {
        value = tmdbId?.toIntOrNull()?.let { TmdbChartPages.getInstance(context).bestRank(it, contentType) }
    }
    return rank?.let { stringResource(R.string.detail_chart_rank, it.rank, stringResource(ChartRows.titleRes(it.chart))) }
}
