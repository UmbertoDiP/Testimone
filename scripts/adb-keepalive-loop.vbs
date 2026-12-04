' Genoma ADB Keepalive — loop invisibile (fallback senza elevazione).
' Perche': il Task Scheduler nega la creazione del task a un utente non elevato ("Accesso negato").
' Qui il presidio parte al logon da HKCU\...\Run (wscript.exe, zero finestre) e ripete il keepalive
' ogni 5 minuti. Idempotente: il keepalive stesso riconnette solo se serve.
Dim sh, fso, script, i
Set sh = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
script = fso.GetParentFolderName(WScript.ScriptFullName) & "\genoma-adb-keepalive.ps1"
If Not fso.FileExists(script) Then
  script = "C:\Users\umber\Documents\MyProjects\08-mobile-apps\ShiftRecorder\scripts\genoma-adb-keepalive.ps1"
End If
Do
  sh.Run "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File """ & script & """ -Once", 0, True
  WScript.Sleep 120000
Loop
