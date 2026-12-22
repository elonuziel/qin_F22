# Local Cloud Backup Manifest

Exact file-by-file inventory (metadata and SHA-256 checksums only — **no** file contents or personal data) of the gitignored `_local_cloud_backup/` folder.

> [!IMPORTANT]
> Git ignores `_local_cloud_backup/` so it cannot automatically tell whether you uploaded it. Update the checklist below once you copy it to your private cloud or external drive.

## Cloud Upload Checklist

- [ ] Uploaded `_local_cloud_backup/` to private cloud storage (location: `<fill in>`, date: `<YYYY-MM-DD>`)
- [ ] Verified copy integrity with `scripts/verify-backup.ps1 -CheckHash` (second copy on external drive optional)
- [ ] Stored `keys/debug.keystore` securely (optional: add as GitHub Secret `QIN_GESTURES_KEYSTORE_B64`)

## Verify Locally

```powershell
# Fast check (existence + exact byte size)
powershell -ExecutionPolicy Bypass -File .\scripts\verify-backup.ps1

# Full SHA-256 check (slower because super.bin is 8 GB)
powershell -ExecutionPolicy Bypass -File .\scripts\verify-backup.ps1 -CheckHash
```

## File Inventory (79 files, 13.04 GiB / 14,005,893,076 bytes)

| Path (relative to `_local_cloud_backup/`) | Size (bytes) | SHA-256 |
| --- | ---: | --- |
| `backups/dialer_messaging/audio_policy_configuration.xml.orig` | 19,545 | `37beed9b5e75789247caa1bbd0a056c1c51c8e32b23e4a2b90a51874a6e7a738` |
| `backups/dialer_messaging/dialer_msg_data_bak.tar.gz` | 809,566 | `13d66b57bf7b0283e4048e62f20eacf1d9902045fac4cff164dbcc3e85087ac5` |
| `backups/dialer_messaging/libaudiopolicymanagerdefault.so.orig` | 676,368 | `102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab` |
| `backups/dialer_messaging/roles_before.txt` | 46 | `487e103de8d2c9f3a94a8ded727aadd8edce53da1023342e71f7f3f3c0bcb2d2` |
| `backups/dialer_messaging/SpeechVol_AudioParam.xml.orig` | 4,325 | `05a08230e8021276baecddc7d50e9d47055519fd45e6eb34f486209434215096` |
| `backups/dialer_messaging/system_Dialer/Dialer.apk` | 27,277,251 | `908e5a3d6056908da53a2ff012b2df74131bc412db497d361f6e86a696d1b95b` |
| `backups/dialer_messaging/system_messaging/messaging.apk` | 36,829,031 | `e7edb3190e6d849b9451ad4493582934fb6fff3276402ed45118ee7ab95cfd37` |
| `installing_dumb/dumber_os-20261215-gapps31-signed.img.gz` | 1,076,315,232 | `16ba131e78f0b0c6c412964c83a0d65b5e8be349ee6fa2d32265df12a5310b4a` |
| `installing_dumb/dumber_os-20261215-vanilla31-signed.img.gz` | 1,013,426,532 | `0bd3741c772688ad40ee23ea764f4e7d66d1935a1095507a0bcd075a94715d15` |
| `installing_dumb/UsbDk_1.0.22_x64.msi` | 6,348,800 | `91f6f695e1e13c656024e6d3b55620bf08d8835ef05ee0496935ba6bb62466a5` |
| `keys/debug.keystore` | 2,138 | `b40c3c609809c4ef9033538f84501e95dfd8e0205bdd8dcc0e9c840d6f6a3ee7` |
| `mtk_backup/.state` | 364 | `5f334e0038a4353eb36d82f1b9df34f2e512e7f18647c3c4e31dd6e142e944b5` |
| `mtk_backup/dumber_os-20261215-vanilla31-signed.img` | 2,215,886,848 | `f704e13834d9fab64119074271d2836cb4d03456ac8ad298d1aa04f7abccb7f9` |
| `mtk_backup/hwparam.json` | 183 | `641b02521d642e8a9e1ad78dd8c563fa4071faa8c0c17b7dd64a4796b4a956b5` |
| `mtk_backup/misc_fastboot.bin` | 524,288 | `6714eab1707c36afd599577884e97c1943c93c4c0394d81250f17a8f68512273` |
| `mtk_backup/misc_fastbootd.bin` | 524,288 | `586fb05d8b0b23b7f3d5650f2752f378ad4cb32e720769baed7e749b12189271` |
| `mtk_backup/para_fastboot.bin` | 524,288 | `5eabf185c3aea4bef568e9cd92b63a07d9e47c14b258c6a383d3bfe25a00e747` |
| `mtk_backup/preloader_agn_1244ro_mt6769s_mx6432.bin` | 310,816 | `2afa4215c336b725337dffb18f22e271f7675445cf2a921db32d5f00cd501aba` |
| `mtk_backup/stock_backup/.state` | 364 | `5f334e0038a4353eb36d82f1b9df34f2e512e7f18647c3c4e31dd6e142e944b5` |
| `mtk_backup/stock_backup/boot_a.bin` | 33,554,432 | `85a00f5a32090a79d1f36d95a38eb07bb8e1ed7ad9893db57c85f8fa1579cf64` |
| `mtk_backup/stock_backup/boot_b.bin` | 33,554,432 | `83ee47245398adee79bd9c0a8bc57b821e92aba10f5f9ade8a5d1fae4d8c4302` |
| `mtk_backup/stock_backup/boot_para.bin` | 27,262,976 | `f58ae24dd2755e2ae5ae0d7f99e96375ba79c6c1cd96f25c1006a1d1dab3a1ab` |
| `mtk_backup/stock_backup/dtbo_a.bin` | 8,388,608 | `c5b07fb089ebbf68f5adb40372ad28db1b624ed37e87ae6e5788471b8132b1af` |
| `mtk_backup/stock_backup/dtbo_b.bin` | 8,388,608 | `2daeb1f36095b44b318410b3f4e8b5d989dcc7bb023d1426c492dab0a3053e74` |
| `mtk_backup/stock_backup/expdb.bin` | 20,971,520 | `39440674dee3dc965839930e3a1cfeee89397f005770c521f5c0f7d308edbce1` |
| `mtk_backup/stock_backup/flashinfo.bin` | 16,777,216 | `3e41f7512be9885137cc34162fbd941cf1f701d9de3f24d3d3cef24e09cc2f5f` |
| `mtk_backup/stock_backup/frp.bin` | 1,048,576 | `238e483d441199eed3df94effe54e8be4fa6f52a7e38cc2db2a88bad04416ace` |
| `mtk_backup/stock_backup/gpt.bin` | 16,896 | `64327d9ed9d57625dd08378bde5194935f093c7b769ae08987ab8d0f8e20bcd0` |
| `mtk_backup/stock_backup/gpt_backup.bin` | 16,896 | `64327d9ed9d57625dd08378bde5194935f093c7b769ae08987ab8d0f8e20bcd0` |
| `mtk_backup/stock_backup/gz_a.bin` | 16,777,216 | `58cfc9c0820de3bed6f65c8fe68983b8d2131ba15acaeb7bd6e9ddeb6d0f166a` |
| `mtk_backup/stock_backup/gz_b.bin` | 16,777,216 | `080acf35a507ac9849cfcba47dc2ad83e01b75663a516279c8b9d243b719643e` |
| `mtk_backup/stock_backup/hwparam.json` | 183 | `641b02521d642e8a9e1ad78dd8c563fa4071faa8c0c17b7dd64a4796b4a956b5` |
| `mtk_backup/stock_backup/lk_a.bin` | 2,097,152 | `d8b786cf05cff9c1841cd9dcbea4635490abe47cb87432b9e3c6cefae5066fab` |
| `mtk_backup/stock_backup/lk_b.bin` | 2,097,152 | `5647f05ec18958947d32874eeb788fa396a05d0bab7c1b71f112ceb7e9b31eee` |
| `mtk_backup/stock_backup/logo.bin` | 9,437,184 | `a5b9498083b17e542236296ee3d904cd28f093f33cad9a84c3165b6d9614f0e0` |
| `mtk_backup/stock_backup/md1img_a.bin` | 134,217,728 | `892beabe976b72561aad9a3b0ca8fd610dad6bb75524ba7f65ef439dbb1c9b43` |
| `mtk_backup/stock_backup/md1img_b.bin` | 134,217,728 | `254bcc3fc4f27172636df4bf32de9f107f620d559b20d760197e452b97453917` |
| `mtk_backup/stock_backup/md_udc.bin` | 23,699,456 | `701a4ceb478ce1fb3ea03c0106b0832eebbd989028bb2267caf842f410e52e0f` |
| `mtk_backup/stock_backup/metadata.bin` | 33,554,432 | `83ee47245398adee79bd9c0a8bc57b821e92aba10f5f9ade8a5d1fae4d8c4302` |
| `mtk_backup/stock_backup/misc.bin` | 524,288 | `e9b503db569121226d905c97cc704d026c5443705c903325fcefb44fc41d8f06` |
| `mtk_backup/stock_backup/nvcfg.bin` | 33,554,432 | `3cfff93255f6ad0c6bf85828b7a877d191f5cd5123d7f7239567c52cc426b9d3` |
| `mtk_backup/stock_backup/nvdata.bin` | 67,108,864 | `688eaa56503ae1aeec88cf0c9a0247573e62e28bd7513b3cb9e70273bf3beb29` |
| `mtk_backup/stock_backup/nvram.bin` | 67,108,864 | `31b9bfeb01e635d973dbd39046753b79a5d81cd5470e4541d241e4c8bfcd9110` |
| `mtk_backup/stock_backup/otp.bin` | 45,088,768 | `39f7c6d38af574fe2c90ef400dfaba8ef8edccd11bdac998a3f8143a86837331` |
| `mtk_backup/stock_backup/para.bin` | 524,288 | `b2fd3920fa789601569487a0a83347a037db317a18ab9663932aed9573bba663` |
| `mtk_backup/stock_backup/preloader_agn_1244ro_mt6769s_mx6432.bin` | 310,816 | `2afa4215c336b725337dffb18f22e271f7675445cf2a921db32d5f00cd501aba` |
| `mtk_backup/stock_backup/proinfo.bin` | 3,145,728 | `bbd05cf6097ac9b1f89ea29d2542c1b7b67ee46848393895f5a9e43fa1f621e5` |
| `mtk_backup/stock_backup/protect1.bin` | 8,388,608 | `b2acd504b3dd1b82d0aae7a0a7aa6175fff944e5e007afed480e0ca3a051a96e` |
| `mtk_backup/stock_backup/protect2.bin` | 11,919,360 | `1c107cf1834a5ae1afc9ba231e87a92545c8afb064bc70be9af22a866bb5f629` |
| `mtk_backup/stock_backup/scp_a.bin` | 6,291,456 | `fc080af107bc4900ff26d50c7106beef41131d9049795c541110852a24d9cba3` |
| `mtk_backup/stock_backup/scp_b.bin` | 6,291,456 | `b69dae56a14d1a8314ed40664c4033ea0a550eea2673e04df42a66ac6b9faf2c` |
| `mtk_backup/stock_backup/sec1.bin` | 2,097,152 | `5647f05ec18958947d32874eeb788fa396a05d0bab7c1b71f112ceb7e9b31eee` |
| `mtk_backup/stock_backup/seccfg.bin` | 8,388,608 | `0cb5781a31db5a404a5b3cc50729bdf2c41316e71fba45a2dcd5e33160c2ff65` |
| `mtk_backup/stock_backup/spmfw_a.bin` | 1,048,576 | `3031cd50fc04c0d9fb842bf1d6c71b567554eb59b3644877e96effb95c56a827` |
| `mtk_backup/stock_backup/spmfw_b.bin` | 1,048,576 | `30e14955ebf1352266dc2ff8067e68104607e750abb9d3b36582b8af909fcb58` |
| `mtk_backup/stock_backup/sspm_a.bin` | 1,048,576 | `8bbe018037fa22a0afef800460b0ba8375987f86107cc6a16d42a757fdeac503` |
| `mtk_backup/stock_backup/sspm_b.bin` | 1,048,576 | `30e14955ebf1352266dc2ff8067e68104607e750abb9d3b36582b8af909fcb58` |
| `mtk_backup/stock_backup/super.bin` | 8,589,934,592 | `a85a4f4ee015f81b2ea31808171b81a15c0d5e0b91bbcb29cfaf72d6b2ff9e95` |
| `mtk_backup/stock_backup/tee_a.bin` | 6,291,456 | `6f51b82198bbd2e9f609a8a43f453101467547eb50b284ccf9b47f95bbe97f6c` |
| `mtk_backup/stock_backup/tee_b.bin` | 6,291,456 | `b69dae56a14d1a8314ed40664c4033ea0a550eea2673e04df42a66ac6b9faf2c` |
| `mtk_backup/stock_backup/vbmeta_a.bin` | 8,388,608 | `d2b92f4f9e8c8dc91599d70f359fc6e47f1c41bb23c9da25b5b383bace42e571` |
| `mtk_backup/stock_backup/vbmeta_b.bin` | 8,388,608 | `2daeb1f36095b44b318410b3f4e8b5d989dcc7bb023d1426c492dab0a3053e74` |
| `mtk_backup/stock_backup/vbmeta_system_a.bin` | 8,388,608 | `c82f7ecc41f0accb1617d29184a8af354931f04fd8a1cde228ec6ab3f5e8adcc` |
| `mtk_backup/stock_backup/vbmeta_system_b.bin` | 8,388,608 | `2daeb1f36095b44b318410b3f4e8b5d989dcc7bb023d1426c492dab0a3053e74` |
| `mtk_backup/stock_backup/vbmeta_vendor_a.bin` | 8,388,608 | `81eacb312afc0f48bcc8d5ac6af27d3e24c7f6cad282c83af768555b1132fbf3` |
| `mtk_backup/stock_backup/vbmeta_vendor_b.bin` | 8,388,608 | `2daeb1f36095b44b318410b3f4e8b5d989dcc7bb023d1426c492dab0a3053e74` |
| `mtk_backup/stock_backup/vendor_boot_a.bin` | 67,108,864 | `3b6a07d0d404fab4e23b6d34bc6696a6a312dd92821332385e5af7c01c421351` |
| `mtk_backup/stock_backup/vendor_boot_b.bin` | 67,108,864 | `3b6a07d0d404fab4e23b6d34bc6696a6a312dd92821332385e5af7c01c421351` |
| `prebuilt/los_dialer_messaging/Dialer.apk` | 14,385,584 | `44feb0546d210fef3a2545a44d0e73eca8618d10af4985ecece874aecf0c81e9` |
| `prebuilt/los_dialer_messaging/libaudiopolicymanagerdefault.so` | 676,368 | `557e2762b5658a6c46006622e94fd9170e754cd6923e525d99563120107edd54` |
| `prebuilt/los_dialer_messaging/messaging.apk` | 11,278,908 | `6bb3af12af0a9412a518cfe261411dd346e6869e9dd0e2edcb9bf74ab9c4c7da` |
| `prebuilt/qin_gestures/QinGestures.apk` | 57,910 | `be10c3f8f07b661140fb2a606a16e48b9907ae01132080e08eeeac853ce1c2fb` |
| `releases/qin_f22_gestures_rotate_edgeback_v1.0.zip` | 44,256 | `b03841a2c6e2a129b5e00ee814a5e7e92a8f77a20b98488d418c09abd69b26c2` |
| `releases/qin_f22_gestures_rotate_edgeback_v1.1.zip` | 52,442 | `e3498e21efdce11cc62ccafa90f648194fecbe73993b222a5e83c89bb88b5fa6` |
| `releases/qin_f22_gestures_rotate_edgeback_v1.2.zip` | 52,441 | `df001ced681fcdbe3b7ea4e92ad780fbd34706a72e5681ef8d812cece4f6b606` |
| `releases/qin_f22_gestures_rotate_edgeback_v1.3.zip` | 52,442 | `626864fc9bf6a07e6c43d7c6be44785ada2934acf7ecbfed17a3411cb105322b` |
| `releases/qin_f22_gestures_rotate_edgeback_v1.4.zip` | 60,660 | `ee372c268daed1bce2945158f966856120cd65009d80b83abe91e095e23f2bc5` |
| `releases/qin_f22_los_dialer_callrec_speaker_fix_v1.0.zip` | 12,307,532 | `26a432d808e5d84d9b11215b9981c19ce1bc1daf0defd630745295caeaa92fad` |
| `releases/qin_f22_los_dialer_callrec_speaker_fix_v1.1.zip` | 12,584,781 | `0bfcaaca8aded28bb731a7dc7771bc061f8e7cdab8e0e294462cae9ab114cd73` |
