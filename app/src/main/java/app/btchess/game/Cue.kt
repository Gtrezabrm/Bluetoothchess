package app.btchess.game

/** A moment worth a sound or a vibration. */
enum class Cue { MOVE, CAPTURE, CHECK, CASTLE, TURN, WIN, LOSE, ILLEGAL, TICK }

/** Something the player should be told in words. */
enum class Notice { DRAW_SENT, DRAW_DECLINED, TAKEBACK_SENT, TAKEBACK_DECLINED, TAKEBACK_NONE }
