package io.github.axon05.gleisbuch.app.data

/** Träwelling hat die Anfrage abgelehnt, mit einer Meldung, die man anzeigen kann. */
class ServerRejectedException(message: String) : Exception(message)
