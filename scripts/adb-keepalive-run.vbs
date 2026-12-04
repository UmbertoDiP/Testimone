' Genoma ADB Keepalive — launcher invisibile (regola 46): nessuna finestra, nessun furto di focus.
' Rigenerabile con genoma-adb-keepalive.ps1 -SetupVbs oppure tenendo questo file come sorgente.
Dim sh, script
Set sh = CreateObject("WScript.Shell")
script = sh.CurrentDirectory & "\genoma-adb-keepalive.ps1"
' Fallback: path assoluto del repo (il task parte con cwd diversa).
If Not CreateObject("Scripting.FileSystemObject").FileExists(script) Then
  script = "C:\Users\umber\Documents\MyProjects\08-mobile-apps\ShiftRecorder\scripts\genoma-adb-keepalive.ps1"
End If
sh.Run "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File """ & script & """ -Once", 0, False
