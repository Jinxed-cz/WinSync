package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.CommandSnippetBox
import com.example.ui.components.MonospacePathBox
import com.example.ui.components.SectionCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SuccessEmerald

private data class GuideStep(
    val id: String,
    val title: String,
    val description: String,
    val commandTitle: String? = null,
    val command: String? = null
)

@Composable
fun GuideScreen(
    completedSteps: Set<String>,
    onToggleStep: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val steps = remember {
        listOf(
            GuideStep(
                id = "step_folder",
                title = "Vytvořte na PC složku pro zálohy",
                description = "Otevřete Průzkumník souborů a vytvořte složku přímo na disku s dostatkem volného místa, např. C:\\ZalohyTelefonu (nebo D:\\ZalohyTelefonu)."
            ),
            GuideStep(
                id = "step_user",
                title = "Vytvořte vyhrazený lokální účet (doporučeno)",
                description = "Ve Windows 11 otevřete PowerShell jako správce a vytvořte samostatný účet jen pro zálohování. Místo „TvojeSilneHeslo123“ zvolte vlastní heslo.",
                commandTitle = "PowerShell (jako správce)",
                command = "net user zaloha TvojeSilneHeslo123 /add"
            ),
            GuideStep(
                id = "step_share",
                title = "Nasdílejte složku přes síť (SMB)",
                description = "Klikněte pravým tlačítkem na složku ZalohyTelefonu → Vlastnosti → Sdílení → Rozšířené sdílení → zaškrtněte Sdílet tuto složku → Oprávnění → přidejte účet „zaloha“ a povolte Úplné řízení (nebo Změnit + Číst)."
            ),
            GuideStep(
                id = "step_network",
                title = "Nastavte síť jako Soukromou & zjistěte IP PC",
                description = "V Nastavení Windows → Síť a internet → Wi-Fi/Ethernet přepněte profil na „Soukromá síť“ (povolí SMB ve Firewallu). Poté zjistěte IP adresu počítače:",
                commandTitle = "Příkazový řádek / PowerShell",
                command = "ipconfig"
            ),
            GuideStep(
                id = "step_24_7",
                title = "Tip pro PC běžící 24/7 (pevná IP a spánek)",
                description = "V Nastavení → Systém → Napájení vypněte automatické přecházení do režimu spánku. V nastavení vašeho Wi-Fi routeru nastavte pro toto PC pevnou IP (DHCP rezervaci), aby se adresa po restartu neměnila."
            ),
            GuideStep(
                id = "step_win11_24h2",
                title = "Kompatibilita s Windows 11 24H2 (pokud nejde přihlásit)",
                description = "Novější Windows 11 24H2 vyžadují podepisování SMB. Při použití vlastního účtu „zaloha“ vše obvykle funguje rovnou; pokud se objeví chyba podpisu, zapněte podepisování v záložce Plán a PC → Pokročilé volby nebo ověřte stav SMB:",
                commandTitle = "PowerShell (pouze kontrola)",
                command = "Get-SmbServerConfiguration | Select EnableSMB2Protocol, RequireSecuritySignature"
            ),
            GuideStep(
                id = "step_port445_fix",
                title = "Oprava: Nelze se spojit s portem 445",
                description = "Pokud vyhledání nenajde žádné PC, spusťte v PowerShellu jako správce tento příkaz — nastaví síť na Soukromou, zapne službu sdílení a povolí příchozí port TCP 445 ve Firewallu Windows:",
                commandTitle = "PowerShell (jako správce) – povolit port 445",
                command = "Get-NetConnectionProfile | Set-NetConnectionProfile -NetworkCategory Private; Set-Service LanmanServer -StartupType Automatic; Start-Service LanmanServer; New-NetFirewallRule -DisplayName 'PC Zaloha SMB 445' -Direction Inbound -Protocol TCP -LocalPort 445 -Action Allow -Profile Private"
            ),
            GuideStep(
                id = "step_port445_check",
                title = "Kontrola, zda PC skutečně naslouchá na portu 445",
                description = "Pokud ani potom spojení neprojde, ověřte tímto příkazem stav portu 445. Zkontrolujte také antivir (ESET, Avast, Norton – mohou blokovat SMB), vypněte VPN a ověřte, že telefon není na „Host / Guest“ Wi-Fi:",
                commandTitle = "PowerShell – ověření portu 445",
                command = "Get-NetTCPConnection -LocalPort 445 -State Listen"
            )
        )
    }

    val doneCount = steps.count { it.id in completedSteps }
    val progress = if (steps.isNotEmpty()) doneCount.toFloat() / steps.size else 0f

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Jak nastavit Windows 11",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Kompletní postup pro přímou lokální zálohu v domácí síti (PC na kabelu LAN i na Wi-Fi) bez cloudu a z více telefonů najednou.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Visual illustration banner
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column {
                    Image(
                        painter = painterResource(id = R.drawable.img_windows_guide_1797614247716),
                        contentDescription = stringResource(R.string.cd_guide_banner),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                    )
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Postup nastavení",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$doneCount / ${steps.size} hotovo",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (doneCount == steps.size) SuccessEmerald else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (doneCount == steps.size) SuccessEmerald else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }
        }

        // Interactive checklist steps
        itemsIndexed(steps, key = { _, item -> item.id }) { index, step ->
            val isDone = step.id in completedSteps
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleStep(step.id) },
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDone) SuccessEmerald else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isDone) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Splněno",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = (index + 1).toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = step.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (step.command != null && step.commandTitle != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            CommandSnippetBox(
                                title = step.commandTitle,
                                command = step.command,
                                onCopied = onCopyMessage
                            )
                        }
                    }
                }
            }
        }

        // Multi-phone sorting structure explanation card
        item {
            SectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Jak funguje více telefonů na jednom PC",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Jedna sdílená složka na Windows 11 stačí pro celou rodinu",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Na každém telefonu zadejte stejnou IP adresu PC, stejnou sdílenou složku a stejný účet. Liší se pouze pole „Název tohoto telefonu“ — aplikace pak automaticky ukládá soubory odděleně:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = """
C:\ZalohyTelefonu\
├── Honza_S24\
│   ├── Fotky\2026\12\...
│   ├── Videa\2026\12\...
│   └── Dokumenty\...
├── Petra_Pixel9\
│   ├── Fotky\2026\12\...
│   └── Dokumenty\...
└── Tablet_Obyvak\
    └── Fotky\2026\12\...
                        """.trimIndent(),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // Quick SMB security & 24/7 PC note
        item {
            SectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Ideální čas pro PC běžící 24/7",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Doporučujeme nastavit různé časy pro jednotlivé telefony (např. 01:30, 02:30, 03:30), aby nenahrávaly velké objemy videí přes domácí síť současně.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = SuccessEmerald)
                    Text(
                        text = "Soukromí: 100 % lokální přenos",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Data nikdy neopouštějí vaši domácí síť (Wi-Fi / Ethernet LAN). Heslo ke sdílené složce je šifrováno hardwarovým klíčem v Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                MonospacePathBox(
                    label = "Rychlé otevření v Průzkumníku Windows",
                    path = "C:\\ZalohyTelefonu",
                    onCopied = onCopyMessage
                )
            }
        }
    }
}
