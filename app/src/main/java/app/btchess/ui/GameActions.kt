package app.btchess.ui

/** Everything the game screen and its dialogs can ask for. */
interface GameActions {
    fun onSquare(s: Int)
    fun choosePromotion(piece: Int)
    fun cancelPromotion()
    fun resign()
    fun offerDraw()
    fun answerDraw(accept: Boolean)
    fun requestTakeback()
    fun answerTakeback(accept: Boolean)
    fun claimWin()
    fun rematch()
    fun openReview()
    fun toggleSound()
    fun toggleVibrate()
    fun toggleFlip()
}
