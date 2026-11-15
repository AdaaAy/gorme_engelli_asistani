Option Explicit
Dim shell, files, root, python, command
Set shell = CreateObject("WScript.Shell")
Set files = CreateObject("Scripting.FileSystemObject")
root = files.GetParentFolderName(WScript.ScriptFullName)
python = files.BuildPath(root, ".venv\Scripts\pythonw.exe")
If Not files.FileExists(python) Then
    MsgBox "Python ortami bulunamadi. Once README dosyasindaki kurulumu uygulayin.", 16, "Gorme Asistani"
    WScript.Quit 1
End If
shell.CurrentDirectory = root
command = Chr(34) & python & Chr(34) & " " & Chr(34) & files.BuildPath(root, "scripts\desktop_app.py") & Chr(34)
shell.Run command, 1, False
