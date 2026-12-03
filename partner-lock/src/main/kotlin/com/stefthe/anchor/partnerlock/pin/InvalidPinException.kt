package com.stefthe.anchor.partnerlock.pin

/** The PIN is not 6 or more ASCII digits. The message never contains the PIN. */
class InvalidPinException : IllegalArgumentException("PIN must be at least ${PinHasher.MIN_LENGTH} digits (0-9)")
