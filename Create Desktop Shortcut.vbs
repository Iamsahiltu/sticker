Set WshShell = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
strPath = fso.GetParentFolderName(WScript.ScriptFullName)
strDesktop = WshShell.SpecialFolders("Desktop")

Set oShortcut = WshShell.CreateShortcut(strDesktop & "\Sticker Studio Pro.lnk")
oShortcut.TargetPath = strPath & "\Sticker Studio Pro.vbs"
oShortcut.WorkingDirectory = strPath
oShortcut.Description = "Launch Sticker Studio Pro"
oShortcut.IconLocation = "shell32.dll, 259"
oShortcut.Save

WScript.Echo "Success! 'Sticker Studio Pro' shortcut created on your Desktop."
