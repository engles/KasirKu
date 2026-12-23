package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.ui.theme.MonoNumberStyle
import com.example.util.ReceiptSharePrinterHelper
import com.example.util.formatDateTime
import com.example.util.formatPrintTimestamp
import com.example.util.formatRupiah
import kotlinx.coroutines.launch

@Composable
fun ReceiptDialog(
    transaction: ProductTransaction,
    storeProfile: StoreProfile,
    onDismiss: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var targetPhone by remember(transaction.id) { mutableStateOf(transaction.contactPhone) }
    var isPrinting by remember { mutableStateOf(false) }
    val printedAtMillis = remember(transaction.id) { System.currentTimeMillis() }

    val receiptLogoFile = remember {
        ReceiptSharePrinterHelper.loadInternalAssetFile(context, "receipt_logo.jpg")
            ?: ReceiptSharePrinterHelper.loadInternalAssetFile(context, "store_logo.jpg")
    }
    val signatureBitmap = remember {
        ReceiptSharePrinterHelper.loadSignatureBitmap(context)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Nota Transaksi",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Format kertas ${if (storeProfile.printerPaperMm == 80L) 80 else 58} mm",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("receipt_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Tutup Nota")
                    }
                }

                // Thermal Receipt Paper Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFFFEFA),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (receiptLogoFile != null) {
                            AsyncImage(
                                model = receiptLogoFile,
                                contentDescription = "Logo Struk",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.img_default_store_logo_1797249032888),
                                contentDescription = "Logo Toko",
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = storeProfile.storeName.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111C18),
                            textAlign = TextAlign.Center
                        )
                        if (storeProfile.address.isNotBlank()) {
                            Text(
                                text = storeProfile.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF41544C),
                                textAlign = TextAlign.Center
                            )
                        }
                        if (storeProfile.phone.isNotBlank()) {
                            Text(
                                text = "Telp: ${storeProfile.phone}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF41544C)
                            )
                        }

                        if (ReceiptSharePrinterHelper.shouldShowQueueNumber(transaction, storeProfile)) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "NO. ANTRIAN: ${transaction.queueNumber}",
                                    style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = Color(0xFFD5DFD9))
                        Spacer(modifier = Modifier.height(8.dp))

                        ReceiptMetaRow("No. Nota", transaction.invoiceNumber)
                        ReceiptMetaRow("Waktu", formatDateTime(transaction.epochMillis))
                        ReceiptMetaRow("Kasir", transaction.operatorName)
                        ReceiptMetaRow("Pelanggan", transaction.contactName)
                        ReceiptMetaRow("Bayar", transaction.paymentMethod)

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = Color(0xFFD5DFD9))
                        Spacer(modifier = Modifier.height(8.dp))

                        transaction.items.forEach { item ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(
                                    text = item.productName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF111C18)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${item.quantity} x ${formatRupiah(item.unitPrice)}",
                                        style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                        color = Color(0xFF41544C)
                                    )
                                    Text(
                                        text = formatRupiah(item.subtotal),
                                        style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                        color = Color(0xFF111C18)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = Color(0xFFD5DFD9))
                        Spacer(modifier = Modifier.height(8.dp))

                        ReceiptMetaRow("Subtotal", formatRupiah(transaction.subtotal))
                        if (transaction.discountAmount > 0) {
                            ReceiptMetaRow("Diskon", "-${formatRupiah(transaction.discountAmount)}")
                        }
                        if (transaction.taxAmount > 0) {
                            ReceiptMetaRow("Pajak", formatRupiah(transaction.taxAmount))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "TOTAL",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111C18)
                            )
                            Text(
                                text = formatRupiah(transaction.totalAmount),
                                style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0B4F3F)
                            )
                        }
                        ReceiptMetaRow("Dibayar", formatRupiah(transaction.paidAmount))
                        ReceiptMetaRow("Kembalian", formatRupiah(transaction.changeAmount))

                        if (signatureBitmap != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Image(
                                bitmap = signatureBitmap.asImageBitmap(),
                                contentDescription = "Tanda tangan toko",
                                modifier = Modifier
                                    .height(52.dp)
                                    .width(140.dp)
                                    .background(Color.White)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        if (storeProfile.receiptFooter.isNotBlank()) {
                            Text(
                                text = storeProfile.receiptFooter,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF41544C),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        Text(
                            text = "Dicetak : ${formatPrintTimestamp(printedAtMillis)}",
                            style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                            color = Color(0xFF41544C),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("receipt_printed_timestamp")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = targetPhone,
                    onValueChange = { targetPhone = it },
                    label = { Text("No. WhatsApp Pelanggan (Opsional)") },
                    placeholder = { Text("08123456789") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                isPrinting = true
                                val text = ReceiptSharePrinterHelper.buildReceiptText(transaction, storeProfile)
                                val res = ReceiptSharePrinterHelper.printEscPosReceipt(
                                    context = context,
                                    printerAddress = storeProfile.printerAddress,
                                    receiptText = text
                                )
                                isPrinting = false
                                res.fold(
                                    onSuccess = { onStatusMessage("Struk dikirim ke printer Bluetooth") },
                                    onFailure = { onStatusMessage(it.localizedMessage ?: "Gagal cetak") }
                                )
                            }
                        },
                        enabled = !isPrinting,
                        modifier = Modifier.weight(1f).testTag("receipt_print_button")
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPrinting) "Mencetak..." else "Cetak BT")
                    }

                    OutlinedButton(
                        onClick = {
                            ReceiptSharePrinterHelper.shareReceiptAsPdf(context, transaction, storeProfile)
                                .onFailure { onStatusMessage("Gagal membuat nota PDF: ${it.localizedMessage}") }
                        },
                        modifier = Modifier.weight(1f).testTag("receipt_share_pdf_button")
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bagikan PDF")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            val text = ReceiptSharePrinterHelper.buildReceiptText(transaction, storeProfile)
                            ReceiptSharePrinterHelper.sendReceiptViaWhatsApp(context, targetPhone, text)
                        },
                        modifier = Modifier.weight(1f).testTag("receipt_whatsapp_button")
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("WhatsApp")
                    }

                    FilledTonalButton(
                        onClick = {
                            ReceiptSharePrinterHelper.shareReceiptAsImage(context, transaction, storeProfile)
                                .onFailure { onStatusMessage("Gagal membuat nota gambar: ${it.localizedMessage}") }
                        },
                        modifier = Modifier.weight(1f).testTag("receipt_share_image_button")
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nota Gambar")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF41544C)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
            color = Color(0xFF111C18)
        )
    }
}
