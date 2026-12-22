package com.ubayanda.spool.boost

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.ubayanda.spool.data.Option
import com.ubayanda.spool.data.Store

class SpoolCallScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        val store = Store(this)
        val incoming = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        val reject = incoming && store.sessionActive && store.enabled(Option.REJECT_CALLS)
        val response = CallResponse.Builder()
        if (reject) response.setDisallowCall(true).setRejectCall(true)
        respondToCall(callDetails, response.build())
    }
}
