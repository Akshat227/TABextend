package com.example.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.StreamProfile
import com.example.core.model.TransportMode
import com.example.decoder.CodecCapabilityInfo
import java.util.Locale

enum class ReceiverTab(
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  CONNECT(R.string.tab_connect, Icons.Filled.CastConnected, Icons.Outlined.CastConnected, "nav_connect"),
  DECODERS(R.string.tab_decoders, Icons.Filled.DeveloperBoard, Icons.Outlined.DeveloperBoard, "nav_decoders"),
  TELEMETRY(R.string.tab_diagnostics, Icons.Filled.Speed, Icons.Outlined.Speed, "nav_telemetry"),
}

@Composable
fun TabExtendMainScreen(
  uiState: TabExtendUiState,
  onHostChange: (String) -> Unit,
  onPortChange: (String) -> Unit,
  onTransportChange: (TransportMode) -> Unit,
  onProfileChange: (StreamProfile) -> Unit,
  onPreferredDecoderChange: (String?) -> Unit,
  onSoftwareFallbackChange: (Boolean) -> Unit,
  onKeepScreenOnChange: (Boolean) -> Unit,
  onRescanCodecs: () -> Unit,
  onLaunchDisplay: () -> Unit,
) {
  var currentTab by rememberSaveable { mutableStateOf(ReceiverTab.CONNECT) }

  BoxWithConstraints(
    modifier =
      Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              MaterialTheme.colorScheme.background,
              Color(0xFF0A1220),
            )
          )
        ),
  ) {
    val useNavigationRail = maxWidth >= 600.dp

    if (useNavigationRail) {
      Row(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
      ) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxHeight(),
        ) {
          Spacer(modifier = Modifier.height(12.dp))
          ReceiverTab.entries.forEach { tab ->
            val selected = currentTab == tab
            NavigationRailItem(
              selected = selected,
              onClick = { currentTab = tab },
              icon = {
                Icon(
                  imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                  contentDescription = stringResource(tab.labelRes),
                )
              },
              label = { Text(stringResource(tab.labelRes)) },
              modifier = Modifier.testTag(tab.testTag),
            )
          }
        }
        ReceiverContentScaffold(
          currentTab = currentTab,
          uiState = uiState,
          onHostChange = onHostChange,
          onPortChange = onPortChange,
          onTransportChange = onTransportChange,
          onProfileChange = onProfileChange,
          onPreferredDecoderChange = onPreferredDecoderChange,
          onSoftwareFallbackChange = onSoftwareFallbackChange,
          onKeepScreenOnChange = onKeepScreenOnChange,
          onRescanCodecs = onRescanCodecs,
          onLaunchDisplay = onLaunchDisplay,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
    } else {
      Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            windowInsets = WindowInsets.navigationBars,
          ) {
            ReceiverTab.entries.forEach { tab ->
              val selected = currentTab == tab
              NavigationBarItem(
                selected = selected,
                onClick = { currentTab = tab },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = stringResource(tab.labelRes),
                  )
                },
                label = { Text(stringResource(tab.labelRes)) },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        },
      ) { innerPadding ->
        ReceiverContentScaffold(
          currentTab = currentTab,
          uiState = uiState,
          onHostChange = onHostChange,
          onPortChange = onPortChange,
          onTransportChange = onTransportChange,
          onProfileChange = onProfileChange,
          onPreferredDecoderChange = onPreferredDecoderChange,
          onSoftwareFallbackChange = onSoftwareFallbackChange,
          onKeepScreenOnChange = onKeepScreenOnChange,
          onRescanCodecs = onRescanCodecs,
          onLaunchDisplay = onLaunchDisplay,
          modifier = Modifier.padding(innerPadding).fillMaxSize(),
        )
      }
    }
  }
}

@Composable
private fun ReceiverContentScaffold(
  currentTab: ReceiverTab,
  uiState: TabExtendUiState,
  onHostChange: (String) -> Unit,
  onPortChange: (String) -> Unit,
  onTransportChange: (TransportMode) -> Unit,
  onProfileChange: (StreamProfile) -> Unit,
  onPreferredDecoderChange: (String?) -> Unit,
  onSoftwareFallbackChange: (Boolean) -> Unit,
  onKeepScreenOnChange: (Boolean) -> Unit,
  onRescanCodecs: () -> Unit,
  onLaunchDisplay: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier,
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
    ) {
      HeaderStatusBar(uiState = uiState)
      when (currentTab) {
        ReceiverTab.CONNECT ->
          ConnectTab(
            uiState = uiState,
            onHostChange = onHostChange,
            onPortChange = onPortChange,
            onTransportChange = onTransportChange,
            onProfileChange = onProfileChange,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onLaunchDisplay = onLaunchDisplay,
          )
        ReceiverTab.DECODERS ->
          DecodersTab(
            uiState = uiState,
            onPreferredDecoderChange = onPreferredDecoderChange,
            onSoftwareFallbackChange = onSoftwareFallbackChange,
            onRescanCodecs = onRescanCodecs,
          )
        ReceiverTab.TELEMETRY ->
          TelemetryTab(uiState = uiState)
      }
    }
  }
}

@Composable
private fun HeaderStatusBar(uiState: TabExtendUiState) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = stringResource(R.string.tagline_display_only),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Surface(
      shape = RoundedCornerShape(999.dp),
      color = MaterialTheme.colorScheme.surfaceVariant,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.secondary),
        )
        Text(
          text = "API ${Build.VERSION.SDK_INT} • ${uiState.sessionState.displayName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectTab(
  uiState: TabExtendUiState,
  onHostChange: (String) -> Unit,
  onPortChange: (String) -> Unit,
  onTransportChange: (TransportMode) -> Unit,
  onProfileChange: (StreamProfile) -> Unit,
  onKeepScreenOnChange: (Boolean) -> Unit,
  onLaunchDisplay: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(18.dp),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Filled.Monitor, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.label_transport_mode), style = MaterialTheme.typography.titleMedium)
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            TransportMode.entries.forEach { mode ->
              val selected = uiState.config.transportMode == mode
              FilterChip(
                selected = selected,
                onClick = { onTransportChange(mode) },
                label = {
                  Text(
                    text = mode.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  ),
                modifier = Modifier.weight(1f).testTag("transport_${mode.name.lowercase()}"),
              )
            }
          }

          if (uiState.config.transportMode != TransportMode.LOCAL_CODEC_SELFTEST) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              OutlinedTextField(
                value = uiState.config.host,
                onValueChange = onHostChange,
                label = { Text(stringResource(R.string.label_host_ip)) },
                placeholder = { Text(stringResource(R.string.hint_host_ip)) },
                singleLine = true,
                modifier = Modifier.weight(2.2f).testTag("host_ip_input"),
              )
              OutlinedTextField(
                value = if (uiState.config.port == 0) "" else uiState.config.port.toString(),
                onValueChange = onPortChange,
                label = { Text(stringResource(R.string.label_port)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("host_port_input"),
              )
            }
          } else {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
              Text(
                text = "Generates real H.264 frames via local MediaCodec AVC encoder and feeds them through MediaCodecH264Decoder -> SurfaceView.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(12.dp),
              )
            }
          }

          if (uiState.validationError != null) {
            Text(
              text = uiState.validationError,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
              modifier = Modifier.testTag("validation_error_text"),
            )
          }
        }
      }
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(18.dp),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Filled.DisplaySettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.label_stream_profile), style = MaterialTheme.typography.titleMedium)
          }
          StreamProfile.entries.forEach { profile ->
            val selected = uiState.config.profile == profile
            Surface(
              shape = RoundedCornerShape(12.dp),
              color =
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
              border =
                BorderStroke(
                  1.dp,
                  if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { onProfileChange(profile) }
                  .testTag("profile_${profile.id}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = profile.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = "Target ~${profile.targetBitrateKbps} kbps • H.264 Low-Latency",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                if (selected) {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected profile",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Keep Screen Awake", style = MaterialTheme.typography.titleMedium)
              Text(
                "Prevents tablet display sleep while streaming.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.config.keepScreenOn,
              onCheckedChange = onKeepScreenOnChange,
              modifier = Modifier.testTag("keep_screen_on_switch"),
            )
          }
        }
      }
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(16.dp),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.Security,
            contentDescription = stringResource(R.string.display_only_badge),
            tint = MaterialTheme.colorScheme.secondary,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.display_only_badge),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.secondary,
            )
            Text(
              text =
                "Active Decoder: ${uiState.selectedDecoder?.name ?: "None"} • " +
                  if (uiState.selectedDecoder?.isHardwareAccelerated == true) "Hardware" else "Software/Auto",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    item {
      Button(
        onClick = onLaunchDisplay,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("launch_display_button"),
      ) {
        Icon(Icons.Filled.CastConnected, contentDescription = null)
        Spacer(modifier = Modifier.width(10.dp))
        Text(stringResource(R.string.action_start_receiver), style = MaterialTheme.typography.titleMedium)
      }
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun DecodersTab(
  uiState: TabExtendUiState,
  onPreferredDecoderChange: (String?) -> Unit,
  onSoftwareFallbackChange: (Boolean) -> Unit,
  onRescanCodecs: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(18.dp),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("H.264 MediaCodec Inventory", style = MaterialTheme.typography.titleLarge)
              Text(
                "Hardware decoders are prioritized automatically for low latency.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onRescanCodecs,
              modifier = Modifier.testTag("rescan_codecs_button"),
            ) {
              Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.action_rescan_codecs))
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Allow Software Decoder Fallback", style = MaterialTheme.typography.bodyLarge)
            Switch(
              checked = uiState.config.allowSoftwareFallback,
              onCheckedChange = onSoftwareFallbackChange,
              modifier = Modifier.testTag("software_fallback_switch"),
            )
          }
        }
      }
    }

    if (uiState.detectedDecoders.isEmpty() && !uiState.isScanningDecoders) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
          shape = RoundedCornerShape(16.dp),
        ) {
          Text(
            text = "No AVC/H.264 MediaCodec decoders reported on this device.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(uiState.detectedDecoders, key = { it.name }) { codec ->
        CodecItemCard(
          codec = codec,
          isSelected = uiState.selectedDecoder?.name == codec.name,
          onSelect = {
            val next = if (uiState.config.preferredDecoderName == codec.name) null else codec.name
            onPreferredDecoderChange(next)
          },
        )
      }
    }
  }
}

@Composable
private fun CodecItemCard(
  codec: CodecCapabilityInfo,
  isSelected: Boolean,
  onSelect: () -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (isSelected) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.colorScheme.surface,
      ),
    border =
      BorderStroke(
        1.dp,
        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
      ),
    shape = RoundedCornerShape(16.dp),
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onSelect)
        .testTag("codec_card_${codec.name}"),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Filled.Memory,
            contentDescription = null,
            tint =
              if (codec.isHardwareAccelerated) MaterialTheme.colorScheme.secondary
              else MaterialTheme.colorScheme.tertiary,
          )
          Text(
            text = codec.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Surface(
          shape = RoundedCornerShape(8.dp),
          color =
            if (codec.isHardwareAccelerated) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Text(
            text = if (codec.isHardwareAccelerated) "HARDWARE" else "SOFTWARE",
            style = MaterialTheme.typography.labelSmall,
            color =
              if (codec.isHardwareAccelerated) MaterialTheme.colorScheme.secondary
              else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }
      Text(
        text =
          "Max ${codec.maxWidth}×${codec.maxHeight} @ ${codec.maxFrameRate} FPS • " +
            "1280×800@30: ${if (codec.supports1280x800At30) "Yes" else "No"} • " +
            "Probe: ${codec.detectionSource}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (codec.supportedProfiles.isNotEmpty()) {
        Text(
          text = "Profiles: ${codec.supportedProfiles.joinToString(", ")}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun TelemetryTab(uiState: TabExtendUiState) {
  val snap = uiState.telemetry
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(18.dp),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Decoder & Frame Statistics", style = MaterialTheme.typography.titleLarge)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("FPS", String.format(Locale.US, "%.1f", snap.currentFps), Modifier.weight(1f))
            StatTile("Bitrate", "${snap.bitrateKbps} kbps", Modifier.weight(1f))
            StatTile("Queue", "${snap.queueDepth}/4", Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("p50 Decode", String.format(Locale.US, "%.2f ms", snap.decodeP50Ms), Modifier.weight(1f))
            StatTile("p95 Decode", String.format(Locale.US, "%.2f ms", snap.decodeP95Ms), Modifier.weight(1f))
            StatTile("p99 Decode", String.format(Locale.US, "%.2f ms", snap.decodeP99Ms), Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Received", snap.framesReceived.toString(), Modifier.weight(1f))
            StatTile("Decoded", snap.framesDecoded.toString(), Modifier.weight(1f))
            StatTile("Dropped", "${snap.framesDroppedQueue + snap.framesDroppedDecoder}", Modifier.weight(1f))
          }
          Text(
            text = "Resolution: ${snap.videoWidth}×${snap.videoHeight} • Decoder: ${snap.activeDecoderName}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(18.dp),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Digitizer & Display-Only Note", style = MaterialTheme.typography.titleMedium)
          Text(
            text =
              "TabExtend never forwards touch, pointer, stylus, or keyboard events to Windows. " +
                "Note that app-level touch ignoring cannot disable a faulty hardware digitizer causing OS-level ghost touches (system-wide digitizer suppression requires root/vendor privileges).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item {
      Text("Session Event Log", style = MaterialTheme.typography.titleMedium)
    }

    if (uiState.logs.isEmpty()) {
      item {
        Text(
          text = "No session events yet.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(uiState.logs) { entry ->
        Surface(
          shape = RoundedCornerShape(10.dp),
          color =
            if (entry.isError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Text(
            text = "[${entry.timestamp}] ${entry.message}",
            style = MaterialTheme.typography.labelSmall,
            color =
              if (entry.isError) MaterialTheme.colorScheme.onErrorContainer
              else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun StatTile(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(10.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
