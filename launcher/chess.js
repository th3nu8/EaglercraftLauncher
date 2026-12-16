/* Panes Chess (a Panes Store app): play anyone on Panes online, or the computer.
 * Online: quick matches by time control, challenges to a named player (friends listed), rematches, clocks, draw
 * offers, resigning and an Elo rating with a leaderboard. The Panes server referees every move with the same rules
 * file (launcher/chess-rules.js) and the app keeps one long-poll open (/api/chess/poll, see server/server.js), even
 * with the window closed, so challenges and "your move" turn up as Panes notifications.
 * Offline: the computer at three levels, using a small alpha-beta search on the same rules. */
(function () {
  'use strict';
  /* Pieces: "cburnett" by Colin M.L. Burnett, GPLv2+ (https://www.gnu.org/licenses/gpl-2.0.txt), as used by Wikipedia and Lichess. */
  var PIECES = {"wK":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgdmlld0JveD0iMCAwIDQ1IDQ1Ij48ZyBmaWxsPSJub25lIiBmaWxsLXJ1bGU9ImV2ZW5vZGQiIHN0cm9rZT0iIzAwMCIgc3Ryb2tlLWxpbmVjYXA9InJvdW5kIiBzdHJva2UtbGluZWpvaW49InJvdW5kIiBzdHJva2Utd2lkdGg9IjEuNSI+PHBhdGggc3Ryb2tlLWxpbmVqb2luPSJtaXRlciIgZD0iTTIyLjUgMTEuNjNWNk0yMCA4aDUiLz48cGF0aCBmaWxsPSIjZmZmIiBzdHJva2UtbGluZWNhcD0iYnV0dCIgc3Ryb2tlLWxpbmVqb2luPSJtaXRlciIgZD0iTTIyLjUgMjVzNC41LTcuNSAzLTEwLjVjMCAwLTEtMi41LTMtMi41cy0zIDIuNS0zIDIuNWMtMS41IDMgMyAxMC41IDMgMTAuNSIvPjxwYXRoIGZpbGw9IiNmZmYiIGQ9Ik0xMS41IDM3YzUuNSAzLjUgMTUuNSAzLjUgMjEgMHYtN3M5LTQuNSA2LTEwLjVjLTQtNi41LTEzLjUtMy41LTE2IDRWMjd2LTMuNWMtMy41LTcuNS0xMy0xMC41LTE2LTQtMyA2IDUgMTAgNSAxMHoiLz48cGF0aCBkPSJNMTEuNSAzMGM1LjUtMyAxNS41LTMgMjEgMG0tMjEgMy41YzUuNS0zIDE1LjUtMyAyMSAwbS0yMSAzLjVjNS41LTMgMTUuNS0zIDIxIDAiLz48L2c+PC9zdmc+","wQ":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGw9IiNmZmYiIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48cGF0aCBkPSJNOCAxMmEyIDIgMCAxIDEtNCAwIDIgMiAwIDEgMSA0IDBtMTYuNS00LjVhMiAyIDAgMSAxLTQgMCAyIDIgMCAxIDEgNCAwTTQxIDEyYTIgMiAwIDEgMS00IDAgMiAyIDAgMSAxIDQgME0xNiA4LjVhMiAyIDAgMSAxLTQgMCAyIDIgMCAxIDEgNCAwTTMzIDlhMiAyIDAgMSAxLTQgMCAyIDIgMCAxIDEgNCAwIi8+PHBhdGggc3Ryb2tlLWxpbmVjYXA9ImJ1dHQiIGQ9Ik05IDI2YzguNS0xLjUgMjEtMS41IDI3IDBsMi0xMi03IDExVjExbC01LjUgMTMuNS0zLTE1LTMgMTUtNS41LTE0VjI1TDcgMTR6Ii8+PHBhdGggc3Ryb2tlLWxpbmVjYXA9ImJ1dHQiIGQ9Ik05IDI2YzAgMiAxLjUgMiAyLjUgNCAxIDEuNSAxIDEgLjUgMy41LTEuNSAxLTEuNSAyLjUtMS41IDIuNS0xLjUgMS41LjUgMi41LjUgMi41IDYuNSAxIDE2LjUgMSAyMyAwIDAgMCAxLjUtMSAwLTIuNSAwIDAgLjUtMS41LTEtMi41LS41LTIuNS0uNS0yIC41LTMuNSAxLTIgMi41LTIgMi41LTQtOC41LTEuNS0xOC41LTEuNS0yNyAweiIvPjxwYXRoIGZpbGw9Im5vbmUiIGQ9Ik0xMS41IDMwYzMuNS0xIDE4LjUtMSAyMiAwTTEyIDMzLjVjNi0xIDE1LTEgMjEgMCIvPjwvZz48L3N2Zz4=","wR":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGw9IiNmZmYiIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48cGF0aCBzdHJva2UtbGluZWNhcD0iYnV0dCIgZD0iTTkgMzloMjd2LTNIOXptMy0zdi00aDIxdjR6bS0xLTIyVjloNHYyaDVWOWg1djJoNVY5aDR2NSIvPjxwYXRoIGQ9Im0zNCAxNC0zIDNIMTRsLTMtMyIvPjxwYXRoIHN0cm9rZS1saW5lY2FwPSJidXR0IiBzdHJva2UtbGluZWpvaW49Im1pdGVyIiBkPSJNMzEgMTd2MTIuNUgxNFYxNyIvPjxwYXRoIGQ9Im0zMSAyOS41IDEuNSAyLjVoLTIwbDEuNS0yLjUiLz48cGF0aCBmaWxsPSJub25lIiBzdHJva2UtbGluZWpvaW49Im1pdGVyIiBkPSJNMTEgMTRoMjMiLz48L2c+PC9zdmc+","wB":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGw9Im5vbmUiIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48ZyBmaWxsPSIjZmZmIiBzdHJva2UtbGluZWNhcD0iYnV0dCI+PHBhdGggZD0iTTkgMzZjMy4zOS0uOTcgMTAuMTEuNDMgMTMuNS0yIDMuMzkgMi40MyAxMC4xMSAxLjAzIDEzLjUgMiAwIDAgMS42NS41NCAzIDItLjY4Ljk3LTEuNjUuOTktMyAuNS0zLjM5LS45Ny0xMC4xMS40Ni0xMy41LTEtMy4zOSAxLjQ2LTEwLjExLjAzLTEzLjUgMS0xLjM1LjQ5LTIuMzIuNDctMy0uNSAxLjM1LTEuOTQgMy0yIDMtMnoiLz48cGF0aCBkPSJNMTUgMzJjMi41IDIuNSAxMi41IDIuNSAxNSAwIC41LTEuNSAwLTIgMC0yIDAtMi41LTIuNS00LTIuNS00IDUuNS0xLjUgNi0xMS41LTUtMTUuNS0xMSA0LTEwLjUgMTQtNSAxNS41IDAgMC0yLjUgMS41LTIuNSA0IDAgMC0uNS41IDAgMnoiLz48cGF0aCBkPSJNMjUgOGEyLjUgMi41IDAgMSAxLTUgMCAyLjUgMi41IDAgMSAxIDUgMHoiLz48L2c+PHBhdGggc3Ryb2tlLWxpbmVqb2luPSJtaXRlciIgZD0iTTE3LjUgMjZoMTBNMTUgMzBoMTVtLTcuNS0xNC41djVNMjAgMThoNSIvPjwvZz48L3N2Zz4=","wN":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGw9Im5vbmUiIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48cGF0aCBmaWxsPSIjZmZmIiBkPSJNMjIgMTBjMTAuNSAxIDE2LjUgOCAxNiAyOUgxNWMwLTkgMTAtNi41IDgtMjEiLz48cGF0aCBmaWxsPSIjZmZmIiBkPSJNMjQgMThjLjM4IDIuOTEtNS41NSA3LjM3LTggOS0zIDItMi44MiA0LjM0LTUgNC0xLjA0Mi0uOTQgMS40MS0zLjA0IDAtMy0xIDAgLjE5IDEuMjMtMSAyLTEgMC00LjAwMyAxLTQtNCAwLTIgNi0xMiA2LTEyczEuODktMS45IDItMy41Yy0uNzMtLjk5NC0uNS0yLS41LTMgMS0xIDMgMi41IDMgMi41aDJzLjc4LTEuOTkyIDIuNS0zYzEgMCAxIDMgMSAzIi8+PHBhdGggZmlsbD0iIzAwMCIgZD0iTTkuNSAyNS41YS41LjUgMCAxIDEtMSAwIC41LjUgMCAxIDEgMSAwbTUuNDMzLTkuNzVhLjUgMS41IDMwIDEgMS0uODY2LS41LjUgMS41IDMwIDEgMSAuODY2LjUiLz48L2c+PC9zdmc+","wP":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxwYXRoIGZpbGw9IiNmZmYiIHN0cm9rZT0iIzAwMCIgc3Ryb2tlLWxpbmVjYXA9InJvdW5kIiBzdHJva2Utd2lkdGg9IjEuNSIgZD0iTTIyLjUgOWMtMi4yMSAwLTQgMS43OS00IDQgMCAuODkuMjkgMS43MS43OCAyLjM4QzE3LjMzIDE2LjUgMTYgMTguNTkgMTYgMjFjMCAyLjAzLjk0IDMuODQgMi40MSA1LjAzLTMgMS4wNi03LjQxIDUuNTUtNy40MSAxMy40N2gyM2MwLTcuOTItNC40MS0xMi40MS03LjQxLTEzLjQ3IDEuNDctMS4xOSAyLjQxLTMgMi40MS01LjAzIDAtMi40MS0xLjMzLTQuNS0zLjI4LTUuNjIuNDktLjY3Ljc4LTEuNDkuNzgtMi4zOCAwLTIuMjEtMS43OS00LTQtNHoiLz48L3N2Zz4=","bK":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgdmlld0JveD0iMCAwIDQ1IDQ1Ij48ZyBmaWxsPSJub25lIiBmaWxsLXJ1bGU9ImV2ZW5vZGQiIHN0cm9rZT0iIzAwMCIgc3Ryb2tlLWxpbmVjYXA9InJvdW5kIiBzdHJva2UtbGluZWpvaW49InJvdW5kIiBzdHJva2Utd2lkdGg9IjEuNSI+PHBhdGggc3Ryb2tlLWxpbmVqb2luPSJtaXRlciIgZD0iTTIyLjUgMTEuNlY2Ii8+PHBhdGggZmlsbD0iIzAwMCIgc3Ryb2tlLWxpbmVjYXA9ImJ1dHQiIHN0cm9rZS1saW5lam9pbj0ibWl0ZXIiIGQ9Ik0yMi41IDI1czQuNS03LjUgMy0xMC41YzAgMC0xLTIuNS0zLTIuNXMtMyAyLjUtMyAyLjVjLTEuNSAzIDMgMTAuNSAzIDEwLjUiLz48cGF0aCBmaWxsPSIjMDAwIiBkPSJNMTEuNSAzN2EyMi4zIDIyLjMgMCAwIDAgMjEgMHYtN3M5LTQuNSA2LTEwLjVjLTQtNi41LTEzLjUtMy41LTE2IDRWMjd2LTMuNWMtMy41LTcuNS0xMy0xMC41LTE2LTQtMyA2IDUgMTAgNSAxMHoiLz48cGF0aCBzdHJva2UtbGluZWpvaW49Im1pdGVyIiBkPSJNMjAgOGg1Ii8+PHBhdGggc3Ryb2tlPSIjZWNlY2VjIiBkPSJNMzIgMjkuNXM4LjUtNCA2LTkuN0MzNC4xIDE0IDI1IDE4IDIyLjUgMjQuNnYyLjEtMi4xQzIwIDE4IDkuOSAxNCA3IDE5LjljLTIuNSA1LjYgNC44IDkgNC44IDkiLz48cGF0aCBzdHJva2U9IiNlY2VjZWMiIGQ9Ik0xMS41IDMwYzUuNS0zIDE1LjUtMyAyMSAwbS0yMSAzLjVjNS41LTMgMTUuNS0zIDIxIDBtLTIxIDMuNWM1LjUtMyAxNS41LTMgMjEgMCIvPjwvZz48L3N2Zz4=","bQ":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48ZyBzdHJva2U9Im5vbmUiPjxjaXJjbGUgY3g9IjYiIGN5PSIxMiIgcj0iMi43NSIvPjxjaXJjbGUgY3g9IjE0IiBjeT0iOSIgcj0iMi43NSIvPjxjaXJjbGUgY3g9IjIyLjUiIGN5PSI4IiByPSIyLjc1Ii8+PGNpcmNsZSBjeD0iMzEiIGN5PSI5IiByPSIyLjc1Ii8+PGNpcmNsZSBjeD0iMzkiIGN5PSIxMiIgcj0iMi43NSIvPjwvZz48cGF0aCBzdHJva2UtbGluZWNhcD0iYnV0dCIgZD0iTTkgMjZjOC41LTEuNSAyMS0xLjUgMjcgMGwyLjUtMTIuNUwzMSAyNWwtLjMtMTQuMS01LjIgMTMuNi0zLTE0LjUtMyAxNC41LTUuMi0xMy42TDE0IDI1IDYuNSAxMy41eiIvPjxwYXRoIHN0cm9rZS1saW5lY2FwPSJidXR0IiBkPSJNOSAyNmMwIDIgMS41IDIgMi41IDQgMSAxLjUgMSAxIC41IDMuNS0xLjUgMS0xLjUgMi41LTEuNSAyLjUtMS41IDEuNS41IDIuNS41IDIuNSA2LjUgMSAxNi41IDEgMjMgMCAwIDAgMS41LTEgMC0yLjUgMCAwIC41LTEuNS0xLTIuNS0uNS0yLjUtLjUtMiAuNS0zLjUgMS0yIDIuNS0yIDIuNS00LTguNS0xLjUtMTguNS0xLjUtMjcgMHoiLz48cGF0aCBmaWxsPSJub25lIiBzdHJva2UtbGluZWNhcD0iYnV0dCIgZD0iTTExIDM4LjVhMzUgMzUgMSAwIDAgMjMgMCIvPjxwYXRoIGZpbGw9Im5vbmUiIHN0cm9rZT0iI2VjZWNlYyIgZD0iTTExIDI5YTM1IDM1IDEgMCAxIDIzIDBtLTIxLjUgMi41aDIwbS0yMSAzYTM1IDM1IDEgMCAwIDIyIDBtLTIzIDNhMzUgMzUgMSAwIDAgMjQgMCIvPjwvZz48L3N2Zz4=","bR":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48cGF0aCBzdHJva2UtbGluZWNhcD0iYnV0dCIgZD0iTTkgMzloMjd2LTNIOXptMy41LTcgMS41LTIuNWgxN2wxLjUgMi41em0tLjUgNHYtNGgyMXY0eiIvPjxwYXRoIHN0cm9rZS1saW5lY2FwPSJidXR0IiBzdHJva2UtbGluZWpvaW49Im1pdGVyIiBkPSJNMTQgMjkuNXYtMTNoMTd2MTN6Ii8+PHBhdGggc3Ryb2tlLWxpbmVjYXA9ImJ1dHQiIGQ9Ik0xNCAxNi41IDExIDE0aDIzbC0zIDIuNXpNMTEgMTRWOWg0djJoNVY5aDV2Mmg1VjloNHY1eiIvPjxwYXRoIGZpbGw9Im5vbmUiIHN0cm9rZT0iI2VjZWNlYyIgc3Ryb2tlLWxpbmVqb2luPSJtaXRlciIgc3Ryb2tlLXdpZHRoPSIxIiBkPSJNMTIgMzUuNWgyMW0tMjAtNGgxOW0tMTgtMmgxN20tMTctMTNoMTdNMTEgMTRoMjMiLz48L2c+PC9zdmc+","bB":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGw9Im5vbmUiIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48ZyBmaWxsPSIjMDAwIiBzdHJva2UtbGluZWNhcD0iYnV0dCI+PHBhdGggZD0iTTkgMzZjMy40LTEgMTAuMS40IDEzLjUtMiAzLjQgMi40IDEwLjEgMSAxMy41IDIgMCAwIDEuNi41IDMgMi0uNyAxLTEuNiAxLTMgLjUtMy40LTEtMTAuMS41LTEzLjUtMS0zLjQgMS41LTEwLjEgMC0xMy41IDEtMS40LjUtMi4zLjUtMy0uNSAxLjQtMiAzLTIgMy0yeiIvPjxwYXRoIGQ9Ik0xNSAzMmMyLjUgMi41IDEyLjUgMi41IDE1IDAgLjUtMS41IDAtMiAwLTIgMC0yLjUtMi41LTQtMi41LTQgNS41LTEuNSA2LTExLjUtNS0xNS41LTExIDQtMTAuNSAxNC01IDE1LjUgMCAwLTIuNSAxLjUtMi41IDQgMCAwLS41LjUgMCAyeiIvPjxwYXRoIGQ9Ik0yNSA4YTIuNSAyLjUgMCAxIDEtNSAwIDIuNSAyLjUgMCAxIDEgNSAweiIvPjwvZz48cGF0aCBzdHJva2U9IiNlY2VjZWMiIHN0cm9rZS1saW5lam9pbj0ibWl0ZXIiIGQ9Ik0xNy41IDI2aDEwTTE1IDMwaDE1bS03LjUtMTQuNXY1TTIwIDE4aDUiLz48L2c+PC9zdmc+","bN":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxnIGZpbGw9Im5vbmUiIGZpbGwtcnVsZT0iZXZlbm9kZCIgc3Ryb2tlPSIjMDAwIiBzdHJva2UtbGluZWNhcD0icm91bmQiIHN0cm9rZS1saW5lam9pbj0icm91bmQiIHN0cm9rZS13aWR0aD0iMS41Ij48cGF0aCBmaWxsPSIjMDAwIiBkPSJNMjIgMTBjMTAuNSAxIDE2LjUgOCAxNiAyOUgxNWMwLTkgMTAtNi41IDgtMjEiLz48cGF0aCBmaWxsPSIjMDAwIiBkPSJNMjQgMThjLjM4IDIuOTEtNS41NSA3LjM3LTggOS0zIDItMi44MiA0LjM0LTUgNC0xLjA0LS45NCAxLjQxLTMuMDQgMC0zLTEgMCAuMTkgMS4yMy0xIDItMSAwLTQgMS00LTQgMC0yIDYtMTIgNi0xMnMxLjg5LTEuOSAyLTMuNWMtLjczLTEtLjUtMi0uNS0zIDEtMSAzIDIuNSAzIDIuNWgycy43OC0yIDIuNS0zYzEgMCAxIDMgMSAzIi8+PHBhdGggZmlsbD0iI2VjZWNlYyIgc3Ryb2tlPSIjZWNlY2VjIiBkPSJNOS41IDI1LjVhLjUuNSAwIDEgMS0xIDAgLjUuNSAwIDEgMSAxIDBtNS40My05Ljc1YS41IDEuNSAzMCAxIDEtLjg2LS41LjUgMS41IDMwIDEgMSAuODYuNSIvPjxwYXRoIGZpbGw9IiNlY2VjZWMiIHN0cm9rZT0ibm9uZSIgZD0ibTI0LjU1IDEwLjQtLjQ1IDEuNDUuNS4xNWMzLjE1IDEgNS42NSAyLjQ5IDcuOSA2Ljc1UzM1Ljc1IDI5LjA2IDM1LjI1IDM5bC0uMDUuNWgyLjI1bC4wNS0uNWMuNS0xMC4wNi0uODgtMTYuODUtMy4yNS0yMS4zNHMtNS43OS02LjY0LTkuMTktNy4xNnoiLz48L2c+PC9zdmc+","bP":"data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHN0eWxlPSJjb2xvci1zY2hlbWU6bGlnaHQgb25seSIgd2lkdGg9IjQ1IiBoZWlnaHQ9IjQ1IiB2aWV3Qm94PSIwIDAgNDUgNDUiPjxwYXRoIHN0cm9rZT0iIzAwMCIgc3Ryb2tlLWxpbmVjYXA9InJvdW5kIiBzdHJva2Utd2lkdGg9IjEuNSIgZD0iTTIyLjUgOWE0IDQgMCAwIDAtMy4yMiA2LjM4IDYuNDggNi40OCAwIDAgMC0uODcgMTAuNjVjLTMgMS4wNi03LjQxIDUuNTUtNy40MSAxMy40N2gyM2MwLTcuOTItNC40MS0xMi40MS03LjQxLTEzLjQ3YTYuNDYgNi40NiAwIDAgMC0uODctMTAuNjVBNC4wMSA0LjAxIDAgMCAwIDIyLjUgOXoiLz48L3N2Zz4="};
  var R = window.PanesChessRules;
  var TCS = [['3+2', '3 + 2', 'Blitz'], ['5+0', '5 min', 'Blitz'], ['10+0', '10 min', 'Rapid'], ['15+10', '15 + 10', 'Rapid'], ['untimed', 'No clock', 'Days per move']];
  var TC_NAME = { '3+2': '3 min + 2 s', '5+0': '5 min', '10+0': '10 min', '15+10': '15 min + 10 s', 'untimed': 'No clock' };
  var HOW = { checkmate: 'by checkmate', resigned: 'by resignation', timeout: 'on time', stalemate: 'by stalemate',
    repetition: 'by repetition', fifty: 'by the 50-move rule', material: '(not enough pieces left to win)', agreed: 'by agreement',
    'timeout-draw': '(time ran out, but the other side couldn’t win)' };

  var CSS = ''
    + '.win-chess .win-body{display:flex;flex-direction:column;background:var(--win-bg);color:var(--win-text)}'
    + '.pc{flex:1;min-height:0;display:flex;flex-direction:column}'
    + '.chs-top{display:flex;align-items:center;gap:10px;padding:10px 14px;border-bottom:1px solid var(--sh-line)}'
    + '.chs-top b{font-size:15px}.chs-top .chs-sp{flex:1}.chs-top small{color:var(--win-muted)}'
    + '.chs-back{width:30px;height:30px;border-radius:6px;font-size:20px;line-height:1}.chs-back:hover{background:var(--sh-hover)}'
    + '.chs-scroll{flex:1;min-height:0;overflow:auto;padding:14px}'
    + '.chs-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(280px,1fr));gap:14px;max-width:1100px;margin:0 auto}'
    + '.chs-card{background:var(--win-card);border-radius:10px;padding:14px;min-width:0}'
    + '.chs-card h3{margin:0 0 4px;font-size:15px}.chs-card>p{margin:0 0 10px;color:var(--win-muted);font-size:13px}'
    + '.chs-tcs{display:grid;grid-template-columns:repeat(auto-fill,minmax(92px,1fr));gap:8px}'
    + '.chs-tc{padding:10px 6px;border-radius:8px;background:var(--win-card2);text-align:center;cursor:pointer;border:2px solid transparent}'
    + '.chs-tc:hover{border-color:var(--acc)}.chs-tc b{display:block;font-size:16px}.chs-tc small{color:var(--win-muted);font-size:11px}'
    + '.chs-tc i{display:block;font-style:normal;font-size:11px;color:var(--acc);height:14px}'
    + '.chs-seek{display:flex;align-items:center;gap:10px;padding:10px;border-radius:8px;background:var(--acc-soft)}'
    + '.chs-spin{width:18px;height:18px;border:3px solid var(--acc);border-right-color:transparent;border-radius:50%;animation:chsspin 1s linear infinite}'
    + '@keyframes chsspin{to{transform:rotate(360deg)}}'
    + '.chs-row{display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-top:8px}'
    + '.chs-row input,.chs-row select{height:34px;border-radius:6px;background:var(--win-input);color:var(--win-text);border:1px solid var(--sh-line);padding:0 10px;min-width:0}'
    + '.chs-row input{flex:1}'
    + '.chs-chips{display:flex;gap:6px;flex-wrap:wrap;margin-top:8px}'
    + '.chs-chip{display:flex;align-items:center;gap:6px;padding:3px 10px 3px 3px;border-radius:20px;background:var(--win-card2);cursor:pointer;font-size:13px}'
    + '.chs-chip:hover{background:var(--sh-hover2)}.chs-dot{width:8px;height:8px;border-radius:50%;background:#3ba55d}'
    + '.chs-list{display:flex;flex-direction:column;gap:6px}'
    + '.chs-item{display:flex;align-items:center;gap:10px;padding:8px 10px;border-radius:8px;background:var(--win-card2);cursor:pointer;min-width:0}'
    + '.chs-item:hover{background:var(--sh-hover2)}.chs-item .chs-it{flex:1;min-width:0}.chs-item .chs-it b{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}'
    + '.chs-item small{color:var(--win-muted)}.chs-tag{font-size:11px;font-weight:700;padding:2px 8px;border-radius:10px;background:var(--acc);color:var(--acc-text);white-space:nowrap}'
    + '.chs-tag.gr{background:var(--sh-hover2);color:var(--win-text)}.chs-win{color:#3ba55d}.chs-loss{color:#e5534b}'
    + '.chs-empty{color:var(--win-muted);font-size:13px;padding:4px 2px}'
    + '.chs-lb{width:100%;border-collapse:collapse;font-size:13px}.chs-lb td{padding:5px 4px;border-top:1px solid var(--sh-line)}'
    + '.chs-lb tr.me td{color:var(--acc);font-weight:700}.chs-lb td:last-child{text-align:right;font-variant-numeric:tabular-nums}'
    + '.chs-me{display:flex;align-items:center;gap:12px}.chs-rating{font-size:26px;font-weight:800}'
    /* board screen */
    + '.chs-play{flex:1;min-height:0;display:flex;gap:14px;padding:12px}'
    + '.chs-bbox{flex:1;min-width:0;min-height:0;display:flex;align-items:center;justify-content:center;position:relative;overflow:hidden}'
    + '.chs-board{position:relative;display:grid;grid-template-columns:repeat(8,1fr);grid-template-rows:repeat(8,1fr);border-radius:4px;overflow:hidden;box-shadow:0 6px 24px rgba(0,0,0,.35);touch-action:none;user-select:none;-webkit-user-select:none}'
    + '.chs-sq{position:relative}.chs-sq.l{background:#f0d9b5}.chs-sq.d{background:#b58863}'
    + '.chs-sq.lm.l{background:#cdd26a}.chs-sq.lm.d{background:#aaa23a}.chs-sq.sel{background:#829769!important}'
    + '.chs-sq.chk{background:radial-gradient(circle,#ff3b3b 0,#e5534b 30%,rgba(229,83,75,0) 75%)!important}'
    + '.chs-sq img{position:absolute;inset:0;width:100%;height:100%;pointer-events:none}'
    + '.chs-sq.mv::after{content:"";position:absolute;left:36%;top:36%;width:28%;height:28%;border-radius:50%;background:rgba(20,85,30,.5)}'
    + '.chs-sq.cap::after{content:"";position:absolute;inset:0;border-radius:50%;box-shadow:inset 0 0 0 5px rgba(20,85,30,.5)}'
    + '.chs-co{position:absolute;z-index:1;font-size:11px;font-weight:700;pointer-events:none;line-height:1}'
    + '.chs-co.f{right:3px;bottom:2px}.chs-co.r{left:3px;top:3px}.chs-sq.l .chs-co{color:#b58863}.chs-sq.d .chs-co{color:#f0d9b5}'
    + '.chs-drag{position:fixed;pointer-events:none;z-index:2147483000;transform:translate(-50%,-50%)}'
    + '.chs-promo{position:absolute;inset:0;background:rgba(0,0,0,.45);display:flex;align-items:center;justify-content:center;z-index:3}'
    + '.chs-promo div{display:flex;gap:6px;background:var(--win-card);padding:8px;border-radius:10px}'
    + '.chs-promo img{width:64px;height:64px;border-radius:8px;cursor:pointer;background:var(--win-card2)}.chs-promo img:hover{background:var(--acc-soft)}'
    + '.chs-over{position:absolute;left:50%;top:50%;transform:translate(-50%,-50%);z-index:4;background:var(--win-card);border-radius:12px;padding:18px 22px;text-align:center;box-shadow:0 10px 40px rgba(0,0,0,.5);min-width:220px}'
    + '.chs-over h2{margin:0 0 4px}.chs-over p{margin:0 0 12px;color:var(--win-muted)}.chs-over .chs-row{justify-content:center}'
    + '.chs-side{width:280px;flex:none;display:flex;flex-direction:column;gap:8px;min-height:0}'
    + '.chs-pl{display:flex;align-items:center;gap:10px;padding:8px 10px;border-radius:8px;background:var(--win-card)}'
    + '.chs-pl .chs-it{flex:1;min-width:0}.chs-pl b{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.chs-pl small{color:var(--win-muted)}'
    + '.chs-clock{font:700 22px/1 ui-monospace,Menlo,Consolas,monospace;padding:6px 10px;border-radius:6px;background:var(--win-card2);min-width:84px;text-align:center}'
    + '.chs-clock.run{background:var(--acc);color:var(--acc-text)}.chs-clock.low.run{background:#e5534b;color:#fff}'
    + '.chs-moves{flex:1;min-height:80px;overflow:auto;background:var(--win-card);border-radius:8px;padding:6px;display:grid;grid-template-columns:34px 1fr 1fr;align-content:start;font-size:14px}'
    + '.chs-moves span{padding:3px 6px;border-radius:4px}.chs-moves .n{color:var(--win-muted);text-align:right}'
    + '.chs-moves .m{cursor:pointer}.chs-moves .m:hover{background:var(--sh-hover)}.chs-moves .m.on{background:var(--acc-soft);font-weight:700}'
    + '.chs-nav{display:flex;gap:6px}.chs-nav button{flex:1;height:32px;border-radius:6px;background:var(--win-card2);font-size:16px}'
    + '.chs-acts{display:flex;gap:6px;flex-wrap:wrap}.chs-acts .sh-btn{flex:1;padding:0 8px}'
    + '.chs-note{font-size:13px;padding:8px 10px;border-radius:8px;background:var(--acc-soft)}'
    + '.chs-av{width:32px;height:32px;border-radius:50%;flex:none}'
    + '@container (max-width:700px){.chs-play{flex-direction:column;padding:8px;gap:8px}.chs-bbox{flex:none;height:min(100cqw,60vh)}.chs-side{width:auto;flex:1;min-height:0}.chs-moves{min-height:44px;max-height:120px}.chs-pl{padding:6px 8px}.chs-clock{font-size:18px;min-width:70px}}';

  window.PanesChess = function (o) {
    var el = o.el, toast = o.toast, shell = o.shell;
    var V = null, gotAt = 0;            // the latest view from the server, and when it arrived (for the clocks)
    var win = null, ui = null;
    var screen = { kind: 'lobby' };     // or { kind: 'online', id } or { kind: 'ai', ai }
    var loopGen = 0, looping = false, lb = null, lbAt = 0, seen = null, tickTimer = null, review = null, sel = null, drag = null, flip = false, pending = null;

    function eng() { var e = o.getEngine(); return e && e.signedIn() ? e : null; }
    function api(m, p, j) { var e = eng(); if (!e) return Promise.reject(new Error('Sign in to play online.')); return e.api(m, p, j ? { json: j } : {}); }
    function soc() { return o.social && o.social(); }
    function avatar(name, size) { var s = soc(); if (s && s.avatar) return s.avatar(name, size || 32); var a = el('span', 'chs-av'); a.textContent = name.charAt(0); return a; }
    function friends() { var s = soc(), d = s && s.data && s.data(); return d && d.friends ? d.friends : []; }
    function injectCss() { if (document.getElementById('chs-css')) return; var st = document.createElement('style'); st.id = 'chs-css'; st.textContent = CSS; document.head.appendChild(st); }
    function btn(text, cls, fn) { var b = el('button', 'sh-btn' + (cls ? ' ' + cls : ''), text); b.onclick = fn; return b; }
    function fmt(ms) {
      ms = Math.max(0, ms); var s = Math.ceil(ms / 1000);
      if (ms < 10000) return (Math.floor(ms / 1000)) + '.' + Math.floor((ms % 1000) / 100);
      var h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60;
      return (h ? h + ':' + (m < 10 ? '0' : '') : '') + m + ':' + (x < 10 ? '0' : '') + x;
    }
    function game(id) { if (!V) return null; for (var i = 0; i < V.games.length; i++) if (V.games[i].id === id) return V.games[i]; return null; }
    function myTurn(g) { return g.status === 'active' && (g.moves.length % 2 ? 'b' : 'w') === g.you; }
    function opp(g) { return g.you === 'w' ? g.black : g.white; }
    function resultFor(g) {   // 'win' | 'loss' | 'draw' | 'aborted'
      if (g.reason === 'aborted') return 'aborted';
      if (g.result === '1/2-1/2') return 'draw';
      return (g.result === '1-0') === (g.you === 'w') ? 'win' : 'loss';
    }

    /* ================================================================ live updates (also with the window closed) */
    function ensureLoop() {
      if (looping || !eng() || !shell.installed('chess')) return;
      looping = true; var gen = ++loopGen, since = -1, fails = 0;
      (function next() {
        if (gen !== loopGen) return;
        if (!eng() || !shell.installed('chess')) { looping = false; V = null; seen = null; shell.setBadge('chess', 0); return; }
        api('POST', '/api/chess/poll', { since: since }).then(function (v) {
          if (gen !== loopGen) return;
          fails = 0; since = v.ver; apply(v); next();
        }, function (e) {
          if (gen !== loopGen) return;
          if (e && e.status === 503) { looping = false; return; }
          setTimeout(next, Math.min(30000, 2000 * Math.pow(2, fails++)));
        });
      })();
    }
    setInterval(ensureLoop, 5000);
    shell.onPrefs(function (what) { if (what === 'apps') { ensureLoop(); if (!shell.installed('chess')) shell.setBadge('chess', 0); } });

    function apply(v) {
      var old = seen; V = v; gotAt = Date.now(); pending = null;
      notifyChanges(old);
      seen = { ch: {}, g: {} };
      v.incoming.forEach(function (c) { seen.ch[c.id] = 1; });
      v.games.forEach(function (g) { seen.g[g.id] = { n: g.moves.length, st: g.status, draw: g.drawOffer }; });
      shell.setBadge('chess', v.incoming.length + v.games.filter(myTurn).length);
      render();
    }
    function viewing(id) { return win && !win.hidden && screen.kind === 'online' && screen.id === id && document.hasFocus(); }
    function notifyChanges(old) {
      if (!old) return;   // the first view after starting: no catching-up notifications
      V.incoming.forEach(function (c) {
        if (old.ch[c.id]) return;
        shell.notify({ app: 'chess', title: c.rematch ? c.from.name + ' wants a rematch' : 'Chess challenge from ' + c.from.name, text: TC_NAME[c.tc] + ' · tap to answer',
          onClick: function () { openLobby(); } });
      });
      V.games.forEach(function (g) {
        var was = old.g[g.id], o2 = opp(g).name;
        if (!was) {
          if (g.status === 'active') {
            // matched or accepted from the lobby, or a rematch of the game on screen: go straight to the board
            if (win && !win.hidden && (screen.kind === 'lobby' || (screen.kind === 'online' && g.rematchOf && screen.id === g.rematchOf))) { showGame(g.id); return; }
            shell.notify({ app: 'chess', title: 'Game on against ' + o2, text: 'You’re ' + (g.you === 'w' ? 'white' : 'black') + ' · ' + TC_NAME[g.tc], onClick: function () { showGame(g.id); } });
          }
          return;
        }
        if (viewing(g.id)) { if (g.moves.length > was.n) sound(g.sans[g.sans.length - 1]); return; }
        if (g.status === 'active' && g.moves.length > was.n && myTurn(g)) {
          shell.notify({ app: 'chess', title: 'Your move against ' + o2, text: (g.moves.length + 1 >> 1) + '. ' + (g.moves.length % 2 ? '… ' : '') + g.sans[g.sans.length - 1], onClick: function () { showGame(g.id); } });
        } else if (g.status === 'over' && was.st === 'active') {
          var r = resultFor(g);
          shell.notify({ app: 'chess', title: r === 'win' ? 'You beat ' + o2 + '!' : r === 'loss' ? o2 + ' won' : r === 'draw' ? 'Draw with ' + o2 : 'Game with ' + o2 + ' aborted', text: HOW[g.reason] || '', onClick: function () { showGame(g.id); } });
        } else if (g.drawOffer && g.drawOffer !== g.you && was.draw !== g.drawOffer) {
          shell.notify({ app: 'chess', title: o2 + ' offers a draw', text: 'Tap to answer', onClick: function () { showGame(g.id); } });
        }
      });
    }

    var actx = null;
    function sound(san) {
      try {
        actx = actx || new (window.AudioContext || window.webkitAudioContext)();
        var t = actx.currentTime, osc = actx.createOscillator(), g = actx.createGain(), cap = /x/.test(san || '');
        osc.type = 'triangle'; osc.frequency.setValueAtTime(cap ? 300 : 520, t); osc.frequency.exponentialRampToValueAtTime(cap ? 160 : 300, t + 0.08);
        g.gain.setValueAtTime(0.18, t); g.gain.exponentialRampToValueAtTime(0.001, t + 0.12);
        osc.connect(g); g.connect(actx.destination); osc.start(t); osc.stop(t + 0.13);
      } catch (e) {}
    }

    /* ================================================================ window */
    function open(arg) {
      injectCss();
      if (!win) {
        win = shell.openWindow({ app: 'chess', title: 'Chess', cls: 'win-chess', width: 1000, height: 700, minW: 360, minH: 460,
          onClosed: function () { win = null; ui = null; stopTick(); } });
        ui = el('div', 'pc'); win.body.appendChild(ui);
        try { new ResizeObserver(function () { sizeBoard(); }).observe(win.body); } catch (e) {}
      } else win.show();
      ensureLoop();
      if (arg && arg.game) showGame(arg.game); else render();
      return win;
    }
    function openLobby() { if (!win) open(); screen = { kind: 'lobby' }; review = null; render(); }
    function showGame(id) { if (!win) open(); screen = { kind: 'online', id: id }; review = null; sel = null; var g = game(id); flip = g ? g.you === 'b' : false; render(); }
    function setTitle(t) { if (win && win.setTitle) win.setTitle(t); }
    function render() {
      if (!win || !ui) return;
      if (drag) return;   // don't pull the board out from under a finger; drop() renders afterwards
      if (screen.kind === 'lobby') return renderLobby();
      if (screen.kind === 'online' && !game(screen.id)) { screen = { kind: 'lobby' }; return renderLobby(); }
      renderBoard();
    }

    /* ================================================================ lobby */
    var lobbyEls = null;
    function renderLobby() {
      stopTick(); setTitle('Chess');
      if (!lobbyEls || !ui.contains(lobbyEls.root)) buildLobby();
      fillLobby();
    }
    function buildLobby() {
      ui.textContent = '';
      var top = el('div', 'chs-top'); top.appendChild(shell.appIcon('chess', 26)); top.appendChild(el('b', null, 'Chess'));
      top.appendChild(el('span', 'chs-sp')); var who = el('small'); top.appendChild(who); ui.appendChild(top);
      var sc = el('div', 'chs-scroll'), grid = el('div', 'chs-grid'); sc.appendChild(grid); ui.appendChild(sc);
      var L = lobbyEls = { root: top, who: who };

      // play online
      var c1 = el('div', 'chs-card'); c1.appendChild(el('h3', null, 'Quick match')); c1.appendChild(el('p', null, 'Play whoever on Panes is looking for a game with the same clock.'));
      L.seek = el('div'); c1.appendChild(L.seek); grid.appendChild(c1);

      // challenge
      var c2 = el('div', 'chs-card'); c2.appendChild(el('h3', null, 'Challenge someone')); c2.appendChild(el('p', null, 'Send a game to a friend or anyone on Panes by name.'));
      var row = el('div', 'chs-row'), name = el('input'); name.placeholder = 'Panes name'; name.maxLength = 24; name.style.flex = '1 1 160px'; name.style.minWidth = '140px'; row.appendChild(name);
      var tcSel = el('select'); TCS.forEach(function (t) { var op = el('option', null, TC_NAME[t[0]]); op.value = t[0]; tcSel.appendChild(op); }); tcSel.value = '10+0'; row.appendChild(tcSel);
      var colSel = el('select'); [['random', 'Random colour'], ['w', 'I’m white'], ['b', 'I’m black']].forEach(function (x) { var op = el('option', null, x[1]); op.value = x[0]; colSel.appendChild(op); }); row.appendChild(colSel);
      row.appendChild(btn('Send', 'acc', function () {
        var n = name.value.trim(); if (!n) { name.focus(); return; }
        act('/api/chess/challenge', { to: n, tc: tcSel.value, color: colSel.value }).then(function (v) { if (v) { toast('Challenge sent to ' + n); name.value = ''; } });
      }));
      name.onkeydown = function (e) { if (e.key === 'Enter') row.lastChild.click(); };
      c2.appendChild(row); L.chips = el('div', 'chs-chips'); c2.appendChild(L.chips); L.name = name; grid.appendChild(c2);

      // computer
      var c3 = el('div', 'chs-card'); c3.appendChild(el('h3', null, 'Play the computer')); c3.appendChild(el('p', null, 'No account or internet needed.'));
      var r3 = el('div', 'chs-row'), lv = el('select');
      [['1', 'Easy'], ['2', 'Medium'], ['3', 'Hard']].forEach(function (x) { var op = el('option', null, x[1]); op.value = x[0]; lv.appendChild(op); }); lv.value = '2'; r3.appendChild(lv);
      var col3 = el('select'); [['w', 'Play white'], ['b', 'Play black'], ['random', 'Random']].forEach(function (x) { var op = el('option', null, x[1]); op.value = x[0]; col3.appendChild(op); }); r3.appendChild(col3);
      r3.appendChild(btn('Play', 'acc', function () { startAi(+lv.value, col3.value === 'random' ? (Math.random() < 0.5 ? 'w' : 'b') : col3.value); }));
      c3.appendChild(r3); grid.appendChild(c3);

      // challenges + games
      var c4 = el('div', 'chs-card'); c4.appendChild(el('h3', null, 'Your games')); L.ch = el('div', 'chs-list'); L.games = el('div', 'chs-list');
      c4.appendChild(L.ch); var gap = el('div'); gap.style.height = '8px'; c4.appendChild(gap); c4.appendChild(L.games); grid.appendChild(c4);

      // rating + leaderboard
      var c5 = el('div', 'chs-card'); c5.appendChild(el('h3', null, 'Leaderboard')); L.me = el('div', 'chs-me'); c5.appendChild(L.me);
      L.lb = el('table', 'chs-lb'); c5.appendChild(L.lb); grid.appendChild(c5);
    }
    function fillLobby() {
      var L = lobbyEls, signed = !!eng();
      L.who.textContent = V ? V.me.name + ' · ' + V.me.rating : signed ? 'Connecting…' : 'Not signed in';
      // quick match
      L.seek.textContent = '';
      if (!signed) { L.seek.appendChild(el('div', 'chs-empty', 'Sign in to Panes to play people online. You can still play the computer.')); }
      else if (V && V.seeking) {
        var s = el('div', 'chs-seek'); s.appendChild(el('span', 'chs-spin')); s.appendChild(el('span', null, 'Looking for someone for ' + TC_NAME[V.seeking] + '…'));
        var sp = el('span'); sp.style.flex = '1'; s.appendChild(sp); s.appendChild(btn('Cancel', '', function () { act('/api/chess/unseek', {}); }));
        L.seek.appendChild(s);
      } else {
        var g = el('div', 'chs-tcs');
        TCS.forEach(function (t) {
          var b = el('div', 'chs-tc'); b.appendChild(el('b', null, t[1])); b.appendChild(el('small', null, t[2]));
          var n = V && V.seekers[t[0]] ? V.seekers[t[0]] : 0; b.appendChild(el('i', null, n ? n + ' waiting' : ''));
          b.onclick = function () { act('/api/chess/seek', { tc: t[0] }); };
          g.appendChild(b);
        });
        L.seek.appendChild(g);
      }
      // friends to challenge
      L.chips.textContent = '';
      friends().slice(0, 12).forEach(function (f) {
        var c = el('div', 'chs-chip'); c.appendChild(avatar(f.name, 22));
        if (f.state !== 'offline') c.appendChild(el('span', 'chs-dot'));
        c.appendChild(el('span', null, f.name)); c.title = 'Challenge ' + f.name;
        c.onclick = function () { L.name.value = f.name; L.name.focus(); };
        L.chips.appendChild(c);
      });
      // challenges
      L.ch.textContent = '';
      if (V) {
        V.incoming.forEach(function (c) {
          var it = el('div', 'chs-item'); it.appendChild(avatar(c.from.name, 32));
          var t = el('div', 'chs-it'); t.appendChild(el('b', null, (c.rematch ? 'Rematch from ' : 'Challenge from ') + c.from.name + ' (' + c.from.rating + ')'));
          t.appendChild(el('small', null, TC_NAME[c.tc] + (c.color !== 'random' ? ' · you’re ' + (c.color === 'w' ? 'black' : 'white') : ''))); it.appendChild(t);
          it.appendChild(btn('Play', 'acc', function (e) { e.stopPropagation(); act('/api/chess/answer', { id: c.id, accept: true }); }));
          it.appendChild(btn('No', '', function (e) { e.stopPropagation(); act('/api/chess/answer', { id: c.id, accept: false }); }));
          L.ch.appendChild(it);
        });
        V.outgoing.forEach(function (c) {
          var it = el('div', 'chs-item'); it.appendChild(avatar(c.to.name, 32));
          var t = el('div', 'chs-it'); t.appendChild(el('b', null, 'Waiting for ' + c.to.name)); t.appendChild(el('small', null, TC_NAME[c.tc] + (c.rematch ? ' · rematch' : ''))); it.appendChild(t);
          it.appendChild(btn('Cancel', '', function (e) { e.stopPropagation(); act('/api/chess/cancel', { id: c.id }); }));
          L.ch.appendChild(it);
        });
      }
      // games
      L.games.textContent = '';
      var list = V ? V.games : [];
      if (!list.length) L.games.appendChild(el('div', 'chs-empty', signed ? 'No games yet. Start a quick match or challenge someone.' : 'Your online games show up here.'));
      list.forEach(function (g) {
        var o2 = opp(g), it = el('div', 'chs-item'); it.appendChild(avatar(o2.name, 32));
        var t = el('div', 'chs-it'); t.appendChild(el('b', null, 'vs ' + o2.name + ' (' + o2.rating + ')'));
        var sub = TC_NAME[g.tc] + ' · ' + (g.you === 'w' ? 'white' : 'black') + (g.moves.length ? ' · move ' + ((g.moves.length + 1) >> 1) : '');
        t.appendChild(el('small', null, sub)); it.appendChild(t);
        if (g.status === 'active') it.appendChild(el('span', 'chs-tag' + (myTurn(g) ? '' : ' gr'), myTurn(g) ? 'Your move' : 'Their move'));
        else { var r = resultFor(g); var tg = el('span', 'chs-tag gr ' + (r === 'win' ? 'chs-win' : r === 'loss' ? 'chs-loss' : ''), r === 'win' ? 'Won' : r === 'loss' ? 'Lost' : r === 'draw' ? 'Draw' : 'Aborted'); it.appendChild(tg); }
        it.onclick = function () { showGame(g.id); };
        L.games.appendChild(it);
      });
      // rating + leaderboard (refreshed at most once a minute)
      L.me.textContent = '';
      if (V) {
        L.me.appendChild(el('span', 'chs-rating', String(V.me.rating)));
        L.me.appendChild(el('small', null, V.me.played ? V.me.won + ' won · ' + V.me.lost + ' lost · ' + V.me.drawn + ' drawn' : 'Your rating. Play a game to get on the board.'));
      }
      if (signed && Date.now() - lbAt > 60000) {
        lbAt = Date.now();
        api('GET', '/api/chess/leaderboard').then(function (d) { lb = d; if (lobbyEls) drawLb(); }, function () {});
      }
      drawLb();
    }
    function drawLb() {
      var t = lobbyEls.lb; t.textContent = '';
      if (!lb || !lb.top.length) { var tr0 = el('tr'); var td0 = el('td', 'chs-empty', 'Nobody has played yet.'); td0.style.textAlign = 'left'; tr0.appendChild(td0); t.appendChild(tr0); return; }
      lb.top.forEach(function (x) {
        var tr = el('tr', V && x.name === V.me.name ? 'me' : null);
        tr.appendChild(el('td', null, String(x.rank))); var tn = el('td'); tn.textContent = x.name; tr.appendChild(tn);
        tr.appendChild(el('td', null, x.won + '/' + x.played)); tr.appendChild(el('td', null, String(x.rating)));
        t.appendChild(tr);
      });
    }
    function act(path, body) {   // a chess request; the answer is the new view
      return api('POST', path, body).then(function (v) { apply(v); return v; }, function (e) { toast(e.message || 'That didn’t work.'); return null; });
    }

    /* ================================================================ the board screen */
    var B = null;   // the board screen's elements
    function model() {   // what the board shows: { g: rules game, you, over, white, black, ... }
      if (screen.kind === 'ai') {
        var a = screen.ai;
        return { kind: 'ai', g: a.g, you: a.you, white: a.you === 'w' ? { name: 'You' } : { name: 'Computer · ' + ['', 'Easy', 'Medium', 'Hard'][a.level] },
          black: a.you === 'b' ? { name: 'You' } : { name: 'Computer · ' + ['', 'Easy', 'Medium', 'Hard'][a.level] }, status: a.over ? 'over' : 'active', over: a.over, thinking: a.thinking };
      }
      var v = game(screen.id); if (!v) return null;
      var g = (pending && replayed(v.id, v.moves.concat([pending]))) || replayed(v.id, v.moves) || new R.Game();
      return { kind: 'online', v: v, g: g, you: v.you, white: v.white, black: v.black, status: v.status,
        over: v.status === 'over' ? { result: v.result, reason: v.reason } : null };
    }
    var cache = {};   // the last replayed game, so redraws don't replay every move again
    function replayed(id, moves) {
      var key = id + ':' + moves.join(',');
      if (cache.key !== key) { cache.key = key; cache.g = R.Game.replay(moves); }
      return cache.g;
    }
    function renderBoard() {
      if (!B || !ui.contains(B.root)) buildBoard();
      var m = model(); if (!m) return;
      var g = m.g;
      setTitle(m.kind === 'ai' ? 'Chess · vs computer' : 'Chess · vs ' + (m.you === 'w' ? m.black.name : m.white.name));
      var ply = review === null ? g.moves.length : review;
      var shown = ply === g.moves.length ? g : R.Game.replay(g.moves.slice(0, ply));
      var st = shown.s, last = ply ? shown.moves[ply - 1] : null;
      var check = R.inCheck(st, st.turn) ? (function () { for (var i = 0; i < 64; i++) if (st.b[i] === (st.turn === 'w' ? 'K' : 'k')) return i; return -1; })() : -1;
      var legal = canMove(m) && review === null && sel !== null ? g.legal().filter(function (x) { return x.from === sel; }) : [];
      // squares
      for (var vi = 0; vi < 64; vi++) {
        var sq = viewToSq(vi), d = B.sqs[vi], p = st.b[sq];
        d.className = 'chs-sq ' + (((sq >> 3) + (sq & 7)) % 2 ? 'l' : 'd');
        if (last && (R.sqIndex(last.slice(0, 2)) === sq || R.sqIndex(last.slice(2, 4)) === sq)) d.classList.add('lm');
        if (sq === sel && review === null) d.classList.add('sel');
        if (sq === check) d.classList.add('chk');
        var to = legal.some(function (x) { return x.to === sq; });
        if (to) d.classList.add(p || (st.b[sel] && st.b[sel].toUpperCase() === 'P' && sq === st.ep) ? 'cap' : 'mv');
        var img = d.querySelector('img'), want = p ? PIECES[(R.color(p)) + p.toUpperCase()] : null;
        if (want && drag && drag.from === sq) want = null;   // the dragged piece follows the finger instead
        if (want) { if (!img) { img = el('img'); img.alt = ''; img.draggable = false; d.appendChild(img); } if (img.getAttribute('src') !== want) img.src = want; }
        else if (img) img.remove();
      }
      // players, clocks, moves, actions
      var top = flip ? 'w' : 'b', bot = flip ? 'b' : 'w';
      fillPlayer(B.ptop, m, top); fillPlayer(B.pbot, m, bot);
      fillMoves(g, ply);
      fillActions(m);
      fillOver(m);
      tickClocks();
      if (m.kind === 'online' && m.v.tc !== 'untimed' && m.v.running && m.status === 'active') startTick(); else stopTick();
    }
    function buildBoard() {
      ui.textContent = ''; B = { sqs: [] }; lobbyEls = null;
      var top = el('div', 'chs-top'); top.appendChild(btn('‹', 'chs-back', function () { openLobby(); })); top.firstChild.className = 'chs-back'; top.firstChild.title = 'Back to the lobby';
      B.title = el('b', null, 'Chess'); top.appendChild(B.title); top.appendChild(el('span', 'chs-sp')); B.sub = el('small'); top.appendChild(B.sub);
      var play = el('div', 'chs-play'), box = el('div', 'chs-bbox'), board = el('div', 'chs-board');
      for (var i = 0; i < 64; i++) { var d = el('div', 'chs-sq'); B.sqs.push(d); board.appendChild(d); }
      box.appendChild(board); play.appendChild(box);
      var side = el('div', 'chs-side');
      B.ptop = el('div', 'chs-pl'); B.pbot = el('div', 'chs-pl'); B.moves = el('div', 'chs-moves');
      var nav = el('div', 'chs-nav');
      [['⏮', function () { review = 0; render(); }], ['◀', function () { var n = curGame().moves.length; review = Math.max(0, (review === null ? n : review) - 1); render(); }],
       ['▶', function () { var n = curGame().moves.length; if (review === null) return; review = review + 1 >= n ? null : review + 1; render(); }], ['⏭', function () { review = null; render(); }],
       ['⇅', function () { flip = !flip; coords(); render(); }]].forEach(function (x) { var b = el('button', null, x[0]); b.onclick = x[1]; nav.appendChild(b); });
      nav.lastChild.title = 'Flip the board';
      B.note = el('div', 'chs-note'); B.acts = el('div', 'chs-acts');
      side.appendChild(B.ptop); side.appendChild(B.moves); side.appendChild(nav); side.appendChild(B.note); side.appendChild(B.acts); side.appendChild(B.pbot);
      play.appendChild(side);
      ui.appendChild(top); ui.appendChild(play);
      B.root = top; B.board = board; B.box = box;
      board.addEventListener('pointerdown', down);
      board.addEventListener('contextmenu', function (e) { e.preventDefault(); });
      coords(); sizeBoard();
      try { new ResizeObserver(sizeBoard).observe(box); } catch (e) {}
      requestAnimationFrame(sizeBoard);
    }
    function curGame() { var m = model(); return m ? m.g : new R.Game(); }
    function coords() {
      if (!B) return;
      B.sqs.forEach(function (d, vi) {
        d.querySelectorAll('.chs-co').forEach(function (x) { x.remove(); });
        var sq = viewToSq(vi);
        if (Math.floor(vi / 8) === 7) d.appendChild(el('span', 'chs-co f', 'abcdefgh'[sq & 7]));
        if (vi % 8 === 0) d.appendChild(el('span', 'chs-co r', String((sq >> 3) + 1)));
      });
    }
    function sizeBoard() {
      if (!B || !B.box) return;
      var w = B.box.clientWidth, h = B.box.clientHeight; if (!w || !h) return;
      var s = Math.max(160, Math.floor(Math.min(w, h)));
      B.board.style.width = B.board.style.height = s + 'px';
    }
    function viewToSq(vi) { var r = 7 - Math.floor(vi / 8), f = vi % 8; return flip ? (7 - r) * 8 + (7 - f) : r * 8 + f; }
    function sqAt(x, y) {
      var r = B.board.getBoundingClientRect(); if (x < r.left || y < r.top || x >= r.right || y >= r.bottom) return -1;
      var vi = Math.floor((y - r.top) / (r.height / 8)) * 8 + Math.floor((x - r.left) / (r.width / 8));
      return viewToSq(vi);
    }
    function fillPlayer(box, m, c) {
      box.textContent = '';
      var p = c === 'w' ? m.white : m.black;
      box.appendChild(m.kind === 'ai' && p.name !== 'You' ? shell.appIcon('chess', 32) : avatar(m.kind === 'ai' ? (eng() ? eng().user : 'You') : p.name, 32));
      var t = el('div', 'chs-it'); t.appendChild(el('b', null, p.name + (p.rating ? ' (' + p.rating + ')' : '')));
      var cap = captured(m.g.s, c); t.appendChild(el('small', null, (c === 'w' ? 'White' : 'Black') + (cap ? ' · ' + cap : ''))); box.appendChild(t);
      if (m.kind === 'online' && m.v.tc !== 'untimed') { var ck = el('span', 'chs-clock'); ck.dataset.c = c; box.appendChild(ck); }
      else if (m.kind === 'ai' && m.thinking && m.g.s.turn === c) box.appendChild(el('small', null, 'Thinking…'));
    }
    function captured(s, c) {   // material up, like "+3"
      var val = { p: 1, n: 3, b: 3, r: 5, q: 9, k: 0 }, w = 0, b = 0;
      s.b.forEach(function (p) { if (!p) return; if (p === p.toUpperCase()) w += val[p.toLowerCase()]; else b += val[p]; });
      var d = c === 'w' ? w - b : b - w; return d > 0 ? '+' + d : '';
    }
    function fillMoves(g, ply) {
      var box = B.moves; box.textContent = '';
      for (var i = 0; i < g.sans.length; i += 2) {
        box.appendChild(el('span', 'n', (i / 2 + 1) + '.'));
        [i, i + 1].forEach(function (k) {
          var sp = el('span', 'm' + (k + 1 === ply && ply ? ' on' : ''), g.sans[k] || '');
          if (g.sans[k]) sp.onclick = function () { review = k + 1 === g.moves.length ? null : k + 1; render(); };
          box.appendChild(sp);
        });
      }
      if (review === null) box.scrollTop = box.scrollHeight;
    }
    function fillActions(m) {
      var a = B.acts, note = B.note; a.textContent = ''; note.textContent = ''; note.style.display = 'none';
      function say(t) { note.textContent = t; note.style.display = ''; }
      if (review !== null) say('Looking back at move ' + ((review + 1) >> 1) + '. Press ⏭ to go back to the game.');
      if (m.kind === 'ai') {
        B.sub.textContent = ['', 'Easy', 'Medium', 'Hard'][screen.ai.level] + ' computer';
        if (!m.over) {
          a.appendChild(btn('Take back', '', function () { aiUndo(); }));
          a.appendChild(btn('Resign', '', function () { if (confirm('Resign this game?')) { screen.ai.over = { result: m.you === 'w' ? '0-1' : '1-0', reason: 'resigned' }; render(); } }));
        }
        return;
      }
      var v = m.v;
      B.sub.textContent = TC_NAME[v.tc];
      if (v.status !== 'active') return;
      if (v.firstMoveBy && review === null) say(myTurn(v) ? 'Make your first move' + (v.tc !== 'untimed' ? ' within ' + Math.max(0, Math.round((v.firstMoveBy - (V.now + Date.now() - gotAt)) / 1000)) + ' seconds' : '') + '.' : 'Waiting for ' + opp(v).name + '’s first move.');
      else if (v.drawOffer && v.drawOffer !== v.you) {
        say(opp(v).name + ' offers a draw.');
        a.appendChild(btn('Accept draw', 'acc', function () { act('/api/chess/draw', { game: v.id, action: 'accept' }); }));
        a.appendChild(btn('Decline', '', function () { act('/api/chess/draw', { game: v.id, action: 'decline' }); }));
      } else if (v.drawOffer === v.you) say('You offered a draw.');
      else if (review === null && v.tc === 'untimed') say(myTurn(v) ? 'Your move. No clock: take your time (up to a week).' : 'Waiting for ' + opp(v).name + '. You’ll get a notification when they move.');
      if (v.moves.length < 2) a.appendChild(btn('Abort', '', function () { act('/api/chess/abort', { game: v.id }); }));
      else {
        if (!v.drawOffer) a.appendChild(btn('Offer draw', '', function () { act('/api/chess/draw', { game: v.id, action: 'offer' }); }));
        a.appendChild(btn('Resign', '', function () { if (confirm('Resign against ' + opp(v).name + '?')) act('/api/chess/resign', { game: v.id }); }));
      }
    }
    function fillOver(m) {
      var old = B.box.querySelector('.chs-over'); if (old) old.remove();
      if (!m.over || review !== null || B.dismissed === (m.kind + (m.v ? m.v.id : ''))) return;
      var box = el('div', 'chs-over'), r = m.over, you = m.you, title, sub = HOW[r.reason] || '';
      if (r.reason === 'aborted') { title = 'Game aborted'; sub = 'Nobody’s rating changed.'; }
      else if (r.result === '1/2-1/2') title = 'Draw';
      else title = (r.result === '1-0') === (you === 'w') ? 'You won!' : (m.kind === 'ai' ? 'The computer won' : opp(m.v).name + ' won');
      box.appendChild(el('h2', null, title));
      var extra = m.v && m.v.ratingChange ? ' · rating ' + (m.v.ratingChange[you] >= 0 ? '+' : '') + m.v.ratingChange[you] : '';
      box.appendChild(el('p', null, (sub ? sub.charAt(0).toUpperCase() + sub.slice(1) : '') + extra));
      var row = el('div', 'chs-row');
      if (m.kind === 'ai') row.appendChild(btn('New game', 'acc', function () { startAi(screen.ai.level, screen.ai.you); }));
      else if (m.v.rematch === 'sent') row.appendChild(btn('Rematch sent…', '', function () {}));
      else row.appendChild(btn(m.v.rematch === 'received' ? 'Accept rematch' : 'Rematch', 'acc', function () { act('/api/chess/rematch', { game: m.v.id }); }));
      row.appendChild(btn('Look at the board', '', function () { B.dismissed = m.kind + (m.v ? m.v.id : ''); render(); }));
      row.appendChild(btn('Lobby', '', function () { openLobby(); }));
      box.appendChild(row); B.box.appendChild(box);
    }

    /* clocks: counted down here between server updates */
    function tickClocks() {
      if (!B || screen.kind !== 'online') return;
      var v = game(screen.id); if (!v) return;
      var turn = v.moves.length % 2 ? 'b' : 'w', el2 = ui ? ui.querySelectorAll('.chs-clock') : [];
      for (var i = 0; i < el2.length; i++) {
        var c = el2[i].dataset.c, t = v.clock[c] - (v.running && v.status === 'active' && c === turn ? Date.now() - gotAt : 0);
        el2[i].textContent = fmt(t);
        el2[i].classList.toggle('run', v.status === 'active' && c === turn && v.running);
        el2[i].classList.toggle('low', t < 20000);
      }
    }
    function startTick() { if (!tickTimer) tickTimer = setInterval(tickClocks, 100); }
    function stopTick() { if (tickTimer) { clearInterval(tickTimer); tickTimer = null; } }

    /* ================================================================ moving pieces: tap a piece then a square, or drag */
    function canMove(m) {
      if (!m || m.over || m.status !== 'active') return false;
      if (m.kind === 'ai') return !m.thinking && m.g.s.turn === m.you;
      return !pending && myTurn(m.v);
    }
    function down(e) {
      var m = model(); if (!m || review !== null) return;
      var sq = sqAt(e.clientX, e.clientY); if (sq < 0) return;
      e.preventDefault();
      var s = m.g.s, p = s.b[sq], mine = p && R.color(p) === m.you && canMove(m);
      if (sel !== null && sel !== sq && tryMove(m, sel, sq)) return;
      if (!mine) { sel = null; render(); return; }
      sel = sq; render();
      var img = el('img', 'chs-drag'); img.src = PIECES[R.color(p) + p.toUpperCase()];
      var size = B.board.clientWidth / 8; img.style.width = img.style.height = size + 'px';
      drag = { from: sq, img: img, x0: e.clientX, y0: e.clientY, moved: false, id: e.pointerId };
      try { B.board.setPointerCapture(e.pointerId); } catch (x) {}
      B.board.addEventListener('pointermove', move); B.board.addEventListener('pointerup', up); B.board.addEventListener('pointercancel', up);
    }
    function move(e) {
      if (!drag || e.pointerId !== drag.id) return;
      if (!drag.moved && Math.abs(e.clientX - drag.x0) + Math.abs(e.clientY - drag.y0) > 4) {
        drag.moved = true; document.body.appendChild(drag.img);
        var im = B.sqs[sqToView(drag.from)].querySelector('img'); if (im) im.style.visibility = 'hidden';
      }
      if (drag.moved) { drag.img.style.left = e.clientX + 'px'; drag.img.style.top = e.clientY + 'px'; }
    }
    function up(e) {
      if (!drag || e.pointerId !== drag.id) return;
      var d = drag; drag = null; d.img.remove();
      B.board.removeEventListener('pointermove', move); B.board.removeEventListener('pointerup', up); B.board.removeEventListener('pointercancel', up);
      var im = B.sqs[sqToView(d.from)].querySelector('img'); if (im) im.style.visibility = '';
      if (d.moved) { var to = sqAt(e.clientX, e.clientY); if (to >= 0 && to !== d.from && tryMove(model(), d.from, to)) return; }
      render();
    }
    function sqToView(sq) { for (var i = 0; i < 64; i++) if (viewToSq(i) === sq) return i; return 0; }
    function tryMove(m, from, to) {   // true if it was a move (or a promotion choice is showing)
      if (!canMove(m)) return false;
      var opts = m.g.legal().filter(function (x) { return x.from === from && x.to === to; });
      if (!opts.length) return false;
      if (opts.length > 1) { askPromotion(m, opts[0]); return true; }
      commit(m, R.uci(opts[0]));
      return true;
    }
    function askPromotion(m, mv) {
      var box = el('div', 'chs-promo'), row = el('div');
      ['q', 'r', 'b', 'n'].forEach(function (q) {
        var im = el('img'); im.src = PIECES[m.you + q.toUpperCase()]; im.alt = q;
        im.onclick = function () { box.remove(); commit(m, R.sqName(mv.from) + R.sqName(mv.to) + q); };
        row.appendChild(im);
      });
      box.appendChild(row); box.onclick = function (e) { if (e.target === box) { box.remove(); sel = null; render(); } };
      B.box.appendChild(box);
    }
    function commit(m, uci) {
      sel = null;
      if (m.kind === 'ai') {
        var sn = m.g.move(uci); sound(sn); aiAfter(); return;
      }
      var v = m.v, ply = v.moves.length;
      pending = uci; sound((function () { var x = R.Game.replay(v.moves); return x ? x.move(uci) : ''; })()); render();
      api('POST', '/api/chess/move', { game: v.id, move: uci, ply: ply }).then(function (nv) { apply(nv); }, function (e) { pending = null; toast(e.message || 'That move didn’t go through.'); render(); });
    }

    /* ================================================================ the computer */
    function startAi(level, you) {
      if (!win) open();
      screen = { kind: 'ai', ai: { g: new R.Game(), you: you, level: level, over: null, thinking: false } };
      review = null; sel = null; flip = you === 'b'; B = null; render();
      if (you === 'b') aiAfter();
    }
    function aiAfter() {
      var a = screen.ai; if (!a) return;
      var st = a.g.status(); if (st) { a.over = st; render(); return; }
      if (a.g.s.turn === a.you) { render(); return; }
      a.thinking = true; render();
      setTimeout(function () {
        if (screen.ai !== a) return;
        var mv = think(a.g, a.level);
        a.thinking = false;
        if (mv) sound(a.g.move(R.uci(mv)));
        var s2 = a.g.status(); if (s2) a.over = s2;
        render();
      }, 350);
    }
    function aiUndo() {
      var a = screen.ai; if (!a || a.thinking) return;
      var ms = a.g.moves.slice(0, -1);
      if (ms.length % 2 !== (a.you === 'w' ? 0 : 1)) ms = ms.slice(0, -1);
      if (ms.length < 0) return;
      a.g = R.Game.replay(ms); a.over = null; sel = null; render();
    }
    // a small alpha-beta search: material plus piece-square tables, captures searched first
    var VAL = { p: 100, n: 320, b: 330, r: 500, q: 900, k: 0 };
    var PST = {
      p: [0, 0, 0, 0, 0, 0, 0, 0, 5, 10, 10, -20, -20, 10, 10, 5, 5, -5, -10, 0, 0, -10, -5, 5, 0, 0, 0, 20, 20, 0, 0, 0, 5, 5, 10, 25, 25, 10, 5, 5, 10, 10, 20, 30, 30, 20, 10, 10, 50, 50, 50, 50, 50, 50, 50, 50, 0, 0, 0, 0, 0, 0, 0, 0],
      n: [-50, -40, -30, -30, -30, -30, -40, -50, -40, -20, 0, 5, 5, 0, -20, -40, -30, 5, 10, 15, 15, 10, 5, -30, -30, 0, 15, 20, 20, 15, 0, -30, -30, 5, 15, 20, 20, 15, 5, -30, -30, 0, 10, 15, 15, 10, 0, -30, -40, -20, 0, 0, 0, 0, -20, -40, -50, -40, -30, -30, -30, -30, -40, -50],
      b: [-20, -10, -10, -10, -10, -10, -10, -20, -10, 5, 0, 0, 0, 0, 5, -10, -10, 10, 10, 10, 10, 10, 10, -10, -10, 0, 10, 10, 10, 10, 0, -10, -10, 5, 5, 10, 10, 5, 5, -10, -10, 0, 5, 10, 10, 5, 0, -10, -10, 0, 0, 0, 0, 0, 0, -10, -20, -10, -10, -10, -10, -10, -10, -20],
      r: [0, 0, 0, 5, 5, 0, 0, 0, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, 5, 10, 10, 10, 10, 10, 10, 5, 0, 0, 0, 0, 0, 0, 0, 0],
      q: [-20, -10, -10, -5, -5, -10, -10, -20, -10, 0, 5, 0, 0, 0, 0, -10, -10, 5, 5, 5, 5, 5, 0, -10, 0, 0, 5, 5, 5, 5, 0, -5, -5, 0, 5, 5, 5, 5, 0, -5, -10, 0, 5, 5, 5, 5, 0, -10, -10, 0, 0, 0, 0, 0, 0, -10, -20, -10, -10, -5, -5, -10, -10, -20],
      k: [20, 30, 10, 0, 0, 10, 30, 20, 20, 20, 0, 0, 0, 0, 20, 20, -10, -20, -20, -20, -20, -20, -20, -10, -20, -30, -30, -40, -40, -30, -30, -20, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30]
    };
    function evaluate(s) {   // from the side to move's point of view
      var sc = 0;
      for (var i = 0; i < 64; i++) {
        var p = s.b[i]; if (!p) continue;
        var l = p.toLowerCase(), w = p !== l, v = VAL[l] + PST[l][w ? i : (7 - (i >> 3)) * 8 + (i & 7)];
        sc += w ? v : -v;
      }
      return s.turn === 'w' ? sc : -sc;
    }
    function order(s, ms) {
      return ms.map(function (m) { var c = s.b[m.to]; return { m: m, k: (c ? 10 * VAL[c.toLowerCase()] - VAL[s.b[m.from].toLowerCase()] / 10 : 0) + (m.promo ? 800 : 0) }; })
        .sort(function (a, b) { return b.k - a.k; }).map(function (x) { return x.m; });
    }
    function search(s, depth, alpha, beta, ply, qs) {
      var ms = R.legal(s);
      if (!ms.length) return R.inCheck(s, s.turn) ? -100000 + ply : 0;
      if (depth <= 0) {
        var stand = evaluate(s);
        if (qs <= 0 || stand >= beta) return stand;
        if (stand > alpha) alpha = stand;
        ms = ms.filter(function (m) { return s.b[m.to] || m.promo; });
        if (!ms.length) return stand;
      }
      ms = order(s, ms);
      for (var i = 0; i < ms.length; i++) {
        var sc = -search(R.play(s, ms[i]), depth - 1, -beta, -alpha, ply + 1, depth <= 0 ? qs - 1 : qs);
        if (sc >= beta) return sc;
        if (sc > alpha) alpha = sc;
      }
      return alpha;
    }
    function think(g, level) {
      var s = g.s, ms = order(s, R.legal(s)); if (!ms.length) return null;
      var depth = level === 1 ? 1 : level === 2 ? 2 : 3, noise = level === 1 ? 160 : level === 2 ? 25 : 0;
      var best = null, bestSc = -Infinity;
      ms.forEach(function (m) {
        var n = R.play(s, m), sc = -search(n, depth - 1, -Infinity, Infinity, 1, level === 3 ? 3 : 1) + (noise ? Math.random() * noise : 0);
        // avoid repeating positions when ahead
        var k = R.key(n); if ((g.counts[k] || 0) >= 2 && evaluate(s) > 100) sc -= 300;
        if (sc > bestSc) { bestSc = sc; best = m; }
      });
      return best;
    }

    return { open: open, reopen: function (w, arg) { if (arg && arg.game) showGame(arg.game); }, start: ensureLoop };
  };
})();
