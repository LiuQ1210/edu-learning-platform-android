package com.github.learningplatform.ui.mine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.repository.ShopRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 完整地址开头的省/市/区前缀，省与市允许缺省。
 *
 * 例：「贵州省贵阳市南明区花溪大道北段123号」→ 贵州省贵阳市南明区；
 * 「北京市朝阳区建国路88号」→ 北京市朝阳区。
 */
private val REGION_PREFIX = Regex(
    "^((?:.{2,9}?(?:省|自治区|特别行政区))?(?:.{2,10}?(?:市|自治州|地区|盟))?(?:.{2,10}?(?:区|县|旗)))"
)

data class ShippingAddressUiState(
    val addressId: Long? = null,
    val receiver: String = "",
    val phone: String = "",
    val region: String = "",
    val detail: String = "",
    /** 点过保存后才展示校验错误，避免一进页面就飘红 */
    val attempted: Boolean = false,
    val saved: Boolean = false,
    val errorMessage: String? = null
) {
    val phoneValid: Boolean
        get() = phone.matches(Regex("^1[3-9]\\d{9}$"))

    val receiverError: String
        get() = if (attempted && receiver.isBlank()) "请填写收货人姓名" else ""

    val phoneError: String
        get() = when {
            !attempted -> ""
            phone.isBlank() -> "请填写手机号"
            !phoneValid -> "请输入 11 位手机号"
            else -> ""
        }

    val regionError: String
        get() = if (attempted && region.isBlank()) "请填写所在地区" else ""

    val detailError: String
        get() = if (attempted && detail.isBlank()) "请填写详细地址" else ""

    val isValid: Boolean
        get() = receiver.isNotBlank() &&
            phoneValid &&
            region.isNotBlank() &&
            detail.isNotBlank()
}

@HiltViewModel
class ShippingAddressViewModel @Inject constructor(
    private val shopRepository: ShopRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShippingAddressUiState())
    val uiState: StateFlow<ShippingAddressUiState> = _uiState.asStateFlow()

    init { load() }

    private fun load() {
        viewModelScope.launch {
            val addresses = runCatching { shopRepository.getAddresses() }.getOrDefault(emptyList())
            val address = addresses.firstOrNull { it.isDefault } ?: addresses.firstOrNull()
            address?.let {
                // 后端地址是单字段（detailAddress 里已含省市区）。
                // 直接把整段塞进详细地址、地区留空，用户补填地区保存后会被再前置一次，
                // 出现「贵州省贵阳市南明区 贵州省贵阳市南明区 花溪大道…」的重复拼接。
                // 这里把开头省/市/区拆出来回填地区框，剩下门牌留在详细地址框。
                val (regionPart, detailPart) = splitRegion(it.detailAddress)
                _uiState.value = _uiState.value.copy(
                    addressId = it.addressId,
                    receiver = it.receiverName,
                    phone = it.receiverPhone,
                    region = regionPart,
                    detail = detailPart
                )
            }
        }
    }

    fun onReceiverChange(value: String) {
        _uiState.value = _uiState.value.copy(receiver = value)
    }

    fun onPhoneChange(value: String) {
        _uiState.value = _uiState.value.copy(phone = value.filter { it.isDigit() }.take(11))
    }

    fun onRegionChange(value: String) {
        _uiState.value = _uiState.value.copy(region = value)
    }

    fun onDetailChange(value: String) {
        _uiState.value = _uiState.value.copy(detail = value)
    }

    /**
     * 从完整地址里拆出「省 + 市 + 区/县/旗」前缀。
     *
     * 拆分失败（地址不带行政区）时地区返回空、整段仍留在详细地址，
     * 不会丢数据；保存时还会做一次去重兜底。
     */
    private fun splitRegion(full: String): Pair<String, String> {
        val text = full.trim()
        if (text.isEmpty()) return "" to text
        val match = REGION_PREFIX.find(text) ?: return "" to text
        val region = match.value.trim()
        if (region.isEmpty()) return "" to text
        val rest = text.removePrefix(match.value).trim()
        return if (rest.isEmpty()) "" to text else region to rest
    }

    fun save() {
        val state = _uiState.value.copy(attempted = true, errorMessage = null)
        _uiState.value = state
        if (!state.isValid) return

        viewModelScope.launch {
            try {
                // 地区与详细地址都可能是「完整地址」：若详细地址已以地区开头，
                // 就不能再前置一次，否则每次保存都会多叠一段地区。
                val regionText = state.region.trim()
                val detailText = state.detail.trim()
                val fullAddress = when {
                    regionText.isBlank() -> detailText
                    detailText.isBlank() -> regionText
                    detailText.startsWith(regionText) -> detailText
                    else -> "$regionText $detailText"
                }
                shopRepository.saveAddress(
                    addressId = state.addressId,
                    receiverName = state.receiver,
                    receiverPhone = state.phone,
                    detailAddress = fullAddress,
                    isDefault = true
                )
                _uiState.value = _uiState.value.copy(saved = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(errorMessage = e.readableMessage())
            }
        }
    }
}
