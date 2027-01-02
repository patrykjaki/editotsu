; The installer. build.sh fills ../out/Editotsu and work/, and gives VERSION, NUMBERS (four, for Windows) and SIZE (in KB).
; For this user only, so Windows doesn't ask for an administrator. Without questions: /S, and /D=folder as the last word.
; /UPDATE is what the app starts for a new version of itself, with its folder in EDITOTSU_FOLDER: only the progress, and then the new app.
; The pages and their words are NSIS' own, and the few it lacks are in languages.nsh.
Unicode true
!include MUI2.nsh
!include LogicLib.nsh
!include WinVer.nsh
!include x64.nsh
!include FileFunc.nsh
!include Win\COM.nsh
!include Win\Propkey.nsh

!define APP "Editotsu"
; The program says the same one: by it, Windows finds the name and the icon for the media panel.
!define IDENTITY "ani.editotsu.desktop"
!define LISTED "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP}"

Name "${APP}"
OutFile "out\Editotsu-${VERSION}-windows-x64-setup.exe"
InstallDir "$LOCALAPPDATA\Programs\${APP}"
InstallDirRegKey HKCU "${LISTED}" "InstallLocation"
RequestExecutionLevel user
ManifestDPIAware true
SetCompressor /SOLID lzma
SetCompressorDictSize 64
BrandingText "${APP} ${VERSION}"

VIProductVersion "${NUMBERS}"
VIFileVersion "${NUMBERS}"
VIAddVersionKey /LANG=0 "ProductName" "${APP}"
VIAddVersionKey /LANG=0 "FileDescription" "${APP} Setup"
VIAddVersionKey /LANG=0 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=0 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=0 "LegalCopyright" "${APP}"

Var Updates
Var DataBox
Var WantsDelete

; Nearly white, dark text and one colour, like the Mac's disk image.
!define MUI_ICON "..\icon.ico"
!define MUI_UNICON "..\icon.ico"
!define MUI_BGCOLOR "F5F8F8"
!define MUI_TEXTCOLOR "17212A"
!define MUI_HEADERIMAGE
; For a screen at 100 %. Never stretched: for others there are larger ones, see FitPictures.
!define MUI_HEADERIMAGE_BITMAP "work\header-100.bmp"
!define MUI_HEADERIMAGE_UNBITMAP "work\header-100.bmp"
!define MUI_HEADERIMAGE_BITMAP_STRETCH NoStretchNoCropNoAlign
!define MUI_HEADERIMAGE_UNBITMAP_STRETCH NoStretchNoCropNoAlign
!define MUI_WELCOMEFINISHPAGE_BITMAP "work\side-100.bmp"
!define MUI_WELCOMEFINISHPAGE_BITMAP_STRETCH NoStretchNoCropNoAlign
!define MUI_CUSTOMFUNCTION_GUIINIT FitPictures
!define MUI_CUSTOMFUNCTION_UNGUIINIT un.FitPictures
!define MUI_ABORTWARNING

!define MUI_PAGE_CUSTOMFUNCTION_PRE NotForUpdates
!insertmacro MUI_PAGE_WELCOME
!define MUI_PAGE_CUSTOMFUNCTION_PRE NotForUpdates
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE CloseApp
!insertmacro MUI_PAGE_DIRECTORY
!define MUI_PAGE_CUSTOMFUNCTION_SHOW PaintBar
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN
!define MUI_FINISHPAGE_RUN_FUNCTION StartApp
; NSIS has one more box on this page, and it is what others use for the desktop too.
!define MUI_FINISHPAGE_SHOWREADME
!define MUI_FINISHPAGE_SHOWREADME_TEXT "$(CREATE_DESKTOP)"
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION DesktopShortcut
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!define MUI_PAGE_CUSTOMFUNCTION_PRE NotForUpdates
!insertmacro MUI_PAGE_FINISH

!define MUI_PAGE_CUSTOMFUNCTION_SHOW un.OfferDelete
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE un.Confirmed
!insertmacro MUI_UNPAGE_CONFIRM
!define MUI_PAGE_CUSTOMFUNCTION_SHOW un.PaintBar
!insertmacro MUI_UNPAGE_INSTFILES

!include languages.nsh

!macro Bar un
; The bar takes a colour only without Windows' theme.
Function ${un}PaintBar
    FindWindow $0 "#32770" "" $HWNDPARENT
    GetDlgItem $0 $0 1004
    System::Call 'uxtheme::SetWindowTheme(p r0, w " ", w " ")'
    SendMessage $0 ${PBM_SETBARCOLOR} 0 0x9FAE00
    SendMessage $0 ${PBM_SETBKCOLOR} 0 0xEAE6E2
FunctionEnd
!macroend
!insertmacro Bar ""
!insertmacro Bar "un."

; ---- Pictures as large as their places

!macro Picture scale
    ${If} $0 >= ${scale}
        File "/oname=$PLUGINSDIR\modern-header.bmp" "work\header-${scale}.bmp"
        File "/oname=$PLUGINSDIR\modern-wizard.bmp" "work\side-${scale}.bmp"
    ${EndIf}
!macroend

!macro Pictures un
Function ${un}FitPictures
    ; The header's place is 100 by 35 of the window's own units, which is 150 by 57 pixels at 100 %. They grow with its font.
    System::Call '*(i 0, i 0, i 100, i 35)p.r2'
    System::Call 'user32::MapDialogRect(p $HWNDPARENT, p r2)'
    System::Call '*$2(i, i, i .r0, i .r1)'
    System::Free $2
    IntOp $0 $0 * 100
    IntOp $0 $0 / 150
    IntOp $1 $1 * 100
    IntOp $1 $1 / 56
    ${If} $1 < $0
        StrCpy $0 $1
    ${EndIf}
    ${If} $0 >= 125
        !insertmacro Picture 125
        !insertmacro Picture 150
        !insertmacro Picture 175
        !insertmacro Picture 200
        !insertmacro Picture 250
        !insertmacro Picture 300
        SetBrandingImage /IMGID=1046 "$PLUGINSDIR\modern-header.bmp"
    ${EndIf}
FunctionEnd
!macroend
!insertmacro Pictures ""
!insertmacro Pictures "un."

; ---- A running app

!macro Closing un
; Ends the app in $INSTDIR if it runs, after asking. Another copy elsewhere is left alone.
Function ${un}CloseApp
    Call ${un}IsOpen
    Pop $0
    ${If} $0 == no
        Return
    ${EndIf}
    ; For an update it is closing already.
    ${If} $Updates != yes
        MessageBox MB_OKCANCEL|MB_ICONQUESTION "$(RUNNING)" /SD IDOK IDOK +2
        Abort
    ${EndIf}
    Push "CloseMainWindow()"
    Call ${un}TellApp
    ; Saving and closing a player takes its time.
    StrCpy $1 0
    ${DoWhile} $1 < 60
        Sleep 250
        Call ${un}IsOpen
        Pop $0
        ${If} $0 == no
            Return
        ${EndIf}
        IntOp $1 $1 + 1
    ${Loop}
    MessageBox MB_OKCANCEL|MB_ICONEXCLAMATION "$(STUCK)" /SD IDOK IDOK +2
    Abort
    Push "Kill()"
    Call ${un}TellApp
    Sleep 1000
    Call ${un}IsOpen
    Pop $0
    ${If} $0 == yes
        SetErrorLevel 3
        Abort
    ${EndIf}
FunctionEnd

; Windows lets nobody write into a program that runs.
Function ${un}IsOpen
    StrCpy $2 no
    ${If} ${FileExists} "$INSTDIR\${APP}.exe"
        ClearErrors
        FileOpen $3 "$INSTDIR\${APP}.exe" a
        ${If} ${Errors}
            StrCpy $2 yes
        ${Else}
            FileClose $3
        ${EndIf}
    ${EndIf}
    Push $2
FunctionEnd

Function ${un}TellApp
    Pop $2
    ; Not as text in the command: a folder's name can have an apostrophe.
    System::Call 'kernel32::SetEnvironmentVariable(t "EDITOTSU_FOLDER", t "$INSTDIR")'
    ; The 64-bit one. The other doesn't see where a 64-bit program lies.
    nsExec::Exec '"$WINDIR\sysnative\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -NonInteractive -Command "Get-Process ${APP} -ErrorAction SilentlyContinue | Where-Object { $$_.Path -eq (Join-Path $$env:EDITOTSU_FOLDER ${APP}.exe) } | ForEach-Object { [void]$$_.$2 }"'
    Pop $2
FunctionEnd
!macroend
!insertmacro Closing ""
!insertmacro Closing "un."

; ---- Installing

Function .onInit
    ${IfNot} ${RunningX64}
        Push 1633
        Call Refuse
    ${EndIf}
    ${IfNot} ${AtLeastBuild} 19041
        Push 1150
        Call Refuse
    ${EndIf}
    ${GetParameters} $0
    ClearErrors
    ${GetOptions} $0 "/UPDATE" $1
    ${IfNot} ${Errors}
        StrCpy $Updates yes
        ReadEnvStr $0 EDITOTSU_FOLDER
        ${If} ${FileExists} "$0\Uninstall.exe"
            StrCpy $INSTDIR $0
        ${EndIf}
    ${EndIf}
FunctionEnd

Function NotForUpdates
    ${If} $Updates == yes
        Abort
    ${EndIf}
FunctionEnd

Function .onInstSuccess
    ${If} $Updates == yes
        Call StartApp
    ${EndIf}
FunctionEnd

; With Windows' own words for this error, in the language it is in.
Function Refuse
    Pop $1
    System::Call 'kernel32::FormatMessage(i 0x1200, p 0, i r1, i 0, t .r0, i ${NSIS_MAX_STRLEN}, p 0)'
    MessageBox MB_OK|MB_ICONSTOP "$0" /SD IDOK
    SetErrorLevel 4
    Abort
FunctionEnd

Function StartApp
    SetOutPath "$INSTDIR"
    Exec '"$INSTDIR\${APP}.exe"'
FunctionEnd

Function DesktopShortcut
    Push "$DESKTOP\${APP}.lnk"
    Call Shortcut
    WriteRegDWORD HKCU "${LISTED}" "Desktop" 1
FunctionEnd

; A shortcut that carries the program's identity, which NSIS' own can't.
Function Shortcut
    Exch $9
    !insertmacro ComHlpr_CreateInProcInstance ${CLSID_ShellLink} ${IID_IShellLink} r0 ""
    ${If} $0 P<> 0
        ${IShellLink::SetPath} $0 '("$INSTDIR\${APP}.exe")'
        ${IShellLink::SetWorkingDirectory} $0 '("$INSTDIR")'
        ${IUnknown::QueryInterface} $0 '("${IID_IPropertyStore}",.r1)'
        ${If} $1 P<> 0
            System::Call '*${SYSSTRUCT_PROPERTYKEY}(${PKEY_AppUserModel_ID})p.r2'
            System::Call '*(&w64 "${IDENTITY}")p.r4'
            System::Call '*${SYSSTRUCT_PROPVARIANT}(${VT_LPWSTR},,&i8 r4)p.r3'
            ${IPropertyStore::SetValue} $1 '($2,$3)'
            ${IPropertyStore::Commit} $1 ""
            System::Free $2
            System::Free $3
            System::Free $4
            ${IUnknown::Release} $1 ""
        ${EndIf}
        ${IUnknown::QueryInterface} $0 '("${IID_IPersistFile}",.r1)'
        ${If} $1 P<> 0
            ${IPersistFile::Save} $1 '("$9",1)'
            ${IUnknown::Release} $1 ""
        ${EndIf}
        ${IUnknown::Release} $0 ""
    ${EndIf}
    Pop $9
FunctionEnd

!macro Claim link what
    ReadRegStr $0 HKCR "${link}\shell\open\command" ""
    ${If} $0 == ""
    ${OrIf} $0 == '"$INSTDIR\${APP}.exe" "%1"'
        WriteRegStr HKCU "Software\Classes\${link}" "" "URL:${what}"
        WriteRegStr HKCU "Software\Classes\${link}" "URL Protocol" ""
        WriteRegStr HKCU "Software\Classes\${link}\shell\open\command" "" '"$INSTDIR\${APP}.exe" "%1"'
    ${EndIf}
!macroend

Section
    ${If} ${Silent}
    ${OrIf} $Updates == yes
        SetAutoClose true
        Call CloseApp
    ${EndIf}
    ; Java takes every library in the folder, so none of an older version may stay.
    ${If} ${FileExists} "$INSTDIR\Uninstall.exe"
        ExecWait '"$INSTDIR\Uninstall.exe" /S /UPDATE _?=$INSTDIR'
    ${EndIf}
    SetOutPath "$INSTDIR"
    File /r "..\out\Editotsu\*"
    WriteUninstaller "$INSTDIR\Uninstall.exe"
    Push "$SMPROGRAMS\${APP}.lnk"
    Call Shortcut

    ; The app's own link. An older copy of ours may still have it.
    WriteRegStr HKCU "Software\Classes\editotsu" "" "URL:${APP}"
    WriteRegStr HKCU "Software\Classes\editotsu" "URL Protocol" ""
    WriteRegStr HKCU "Software\Classes\editotsu\shell\open\command" "" '"$INSTDIR\${APP}.exe" "%1"'
    ; The ones for repositories. Who has one keeps it.
    !insertmacro Claim "dantotsu" "Extension repository"
    !insertmacro Claim "aniyomi" "Extension repository"
    !insertmacro Claim "tachiyomi" "Extension repository"
    !insertmacro Claim "mihon" "Extension repository"
    System::Call 'shell32::SHChangeNotify(i 0x08000000, i 0, p 0, p 0)'

    WriteRegStr HKCU "${LISTED}" "DisplayName" "${APP}"
    WriteRegStr HKCU "${LISTED}" "DisplayVersion" "${VERSION}"
    WriteRegStr HKCU "${LISTED}" "DisplayIcon" "$INSTDIR\${APP}.exe"
    WriteRegStr HKCU "${LISTED}" "Publisher" "${APP}"
    WriteRegStr HKCU "${LISTED}" "InstallLocation" "$INSTDIR"
    WriteRegStr HKCU "${LISTED}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
    WriteRegStr HKCU "${LISTED}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
    WriteRegDWORD HKCU "${LISTED}" "EstimatedSize" ${SIZE}
    WriteRegDWORD HKCU "${LISTED}" "NoModify" 1
    WriteRegDWORD HKCU "${LISTED}" "NoRepair" 1
SectionEnd

; ---- Removing

Function un.onInit
    ; Called by a newer installer, which puts everything back: shortcuts stay pinned, links stay ours.
    ${GetParameters} $0
    ClearErrors
    ${GetOptions} $0 "/UPDATE" $1
    ${IfNot} ${Errors}
        StrCpy $Updates yes
    ${EndIf}
FunctionEnd

; One box more on NSIS' page, without a tick: settings, login and downloads stay.
Function un.OfferDelete
    FindWindow $1 "#32770" "" $HWNDPARENT
    System::Call '*(i 0, i 70, i 300, i 82)p.r2'
    System::Call 'user32::MapDialogRect(p r1, p r2)'
    System::Call '*$2(i, i .r3, i .r4, i .r5)'
    System::Free $2
    IntOp $5 $5 - $3
    StrCpy $6 0
    ${If} $(^RTL) == 1
        StrCpy $6 0x400000 ; WS_EX_LAYOUTRTL
    ${EndIf}
    System::Call 'user32::CreateWindowEx(i r6, w "Button", w "$(DELETE_DATA)", i ${__NSD_CheckBox_STYLE}, i 0, i r3, i r4, i r5, p r1, p 0, p 0, p 0)p.s'
    Pop $DataBox
    SendMessage $HWNDPARENT ${WM_GETFONT} 0 0 $2
    SendMessage $DataBox ${WM_SETFONT} $2 1
FunctionEnd

Function un.Confirmed
    SendMessage $DataBox ${BM_GETCHECK} 0 0 $WantsDelete
    Call un.CloseApp
FunctionEnd

!macro GiveBack link
    ReadRegStr $0 HKCU "Software\Classes\${link}\shell\open\command" ""
    ${If} $0 == '"$INSTDIR\${APP}.exe" "%1"'
        DeleteRegKey HKCU "Software\Classes\${link}"
    ${EndIf}
!macroend

Section "Uninstall"
    ${If} ${Silent}
        Call un.CloseApp
    ${EndIf}
    !include work\remove.nsh
    Delete "$INSTDIR\editotsu.log"
    Delete "$INSTDIR\java-error.log"
    ${If} $Updates == yes
        Return
    ${EndIf}
    Delete "$INSTDIR\Uninstall.exe"
    SetOutPath "$TEMP"
    RMDir "$INSTDIR"
    Delete "$SMPROGRAMS\${APP}.lnk"
    ; The menu of its icon would keep what one was watching.
    !insertmacro ComHlpr_CreateInProcInstance ${CLSID_DestinationList} ${IID_ICustomDestinationList} r0 ""
    ${If} $0 P<> 0
        ${ICustomDestinationList::DeleteList} $0 '("${IDENTITY}")'
        ${IUnknown::Release} $0 ""
    ${EndIf}
    ReadRegDWORD $0 HKCU "${LISTED}" "Desktop"
    ${If} $0 == 1
        Delete "$DESKTOP\${APP}.lnk"
    ${EndIf}
    !insertmacro GiveBack "editotsu"
    !insertmacro GiveBack "dantotsu"
    !insertmacro GiveBack "aniyomi"
    !insertmacro GiveBack "tachiyomi"
    !insertmacro GiveBack "mihon"
    System::Call 'shell32::SHChangeNotify(i 0x08000000, i 0, p 0, p 0)'
    DeleteRegKey HKCU "${LISTED}"
    ${If} $WantsDelete == ${BST_CHECKED}
        ; Where the app looks for it.
        ReadEnvStr $0 APPDATA
        ${If} $0 != ""
            RMDir /r "$0\${APP}"
            ; The login is in the Credential Manager, named as in WindowsSecrets.kt.
            System::Call 'advapi32::CredDeleteW(w "$0\${APP}/anilist_token", i 1, i 0)'
        ${EndIf}
    ${EndIf}
SectionEnd
