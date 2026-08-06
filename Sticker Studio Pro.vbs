Set WshShell = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
strPath = fso.GetParentFolderName(WScript.ScriptFullName)

' Find Python executable
strPython = ""
arrPaths = Array( _
    "C:\Users\Acer\AppData\Local\Programs\Python\Python313\pythonw.exe", _
    "C:\Users\Acer\AppData\Local\Programs\Python\Python313\python.exe", _
    WshShell.ExpandEnvironmentStrings("%LOCALAPPDATA%\Programs\Python\Python313\pythonw.exe"), _
    WshShell.ExpandEnvironmentStrings("%LOCALAPPDATA%\Programs\Python\Python313\python.exe") _
)

For Each p In arrPaths
    If fso.FileExists(p) Then
        strPython = p
        Exit For
    End If
Next

If strPython = "" Then
    strPython = "pythonw.exe"
End If

strCmd = """" & strPython & """ """ & strPath & "\studio_app.py"""
WshShell.Run strCmd, 0, False
